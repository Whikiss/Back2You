package cn.edu.lostfound.media;

import cn.edu.lostfound.auth.AccountPrincipal;
import cn.edu.lostfound.item.ItemLifecycleService;
import cn.edu.lostfound.item.ItemRepository;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/items/{itemId}/images")
public class ItemImages {
    private final JdbcTemplate jdbc;
    private final ItemRepository items;
    private final ItemLifecycleService lifecycle;
    private final VisionFeatureService vision;
    private final Path root;
    public ItemImages(JdbcTemplate jdbc,ItemRepository items,ItemLifecycleService lifecycle,VisionFeatureService vision,
            @Value("${UPLOAD_DIR:uploads}") String root) throws IOException {
        this.jdbc=jdbc;this.items=items;this.lifecycle=lifecycle;this.vision=vision;
        this.root=Path.of(root).toAbsolutePath().normalize();Files.createDirectories(this.root);
    }
    public record ImageResponse(long id,String url) {}

    private void requireVisible(long id) {
        if(items.findById(id).isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    @GetMapping
    public List<ImageResponse> list(@PathVariable long itemId) {
        requireVisible(itemId);
        return jdbc.query("SELECT id FROM item_images WHERE item_id=? ORDER BY id",
                (rs,n)->new ImageResponse(rs.getLong(1),"/api/v1/items/"+itemId+"/images/"+rs.getLong(1)),itemId);
    }

    @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional
    public ImageResponse upload(@PathVariable long itemId,@AuthenticationPrincipal AccountPrincipal user,
            @RequestParam MultipartFile file) throws IOException {
        lifecycle.lockOwnedOpen(itemId,user.id());
        if(file.isEmpty() || file.getSize()>5*1024*1024) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,"Image exceeds 5 MB");
        if(jdbc.queryForObject("SELECT COUNT(*) FROM item_images WHERE item_id=?",Integer.class,itemId)>=5)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"At most five images per item");
        BufferedImage image;
        try(var stream=ImageIO.createImageInputStream(new ByteArrayInputStream(file.getBytes()))) {
            var readers=ImageIO.getImageReaders(stream);
            if(!readers.hasNext()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Only PNG or JPEG images are accepted");
            var reader=readers.next();
            try {
                reader.setInput(stream);
                String format=reader.getFormatName();
                if(!format.equalsIgnoreCase("png") && !format.equalsIgnoreCase("jpeg"))
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Only PNG or JPEG images are accepted");
                long pixels=(long)reader.getWidth(0)*reader.getHeight(0);
                if(pixels>16_000_000) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Image dimensions are too large");
                image=reader.read(0);
            } finally { reader.dispose(); }
        } catch(ResponseStatusException e) { throw e; }
        catch(IOException|RuntimeException e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid image"); }
        if(image==null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid image");
        String key=UUID.randomUUID()+".png";
        Path target=root.resolve(key);
        try {
            ImageIO.write(image,"png",target.toFile());
            var keys=new GeneratedKeyHolder();
            jdbc.update(connection->{
                var statement=connection.prepareStatement("INSERT INTO item_images(item_id,storage_key) VALUES (?,?)",new String[]{"id"});
                statement.setLong(1,itemId);statement.setString(2,key);return statement;
            },keys);
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                new org.springframework.transaction.support.TransactionSynchronization() {
                    @Override public void afterCompletion(int status) {
                        if(status!=STATUS_COMMITTED) try { Files.deleteIfExists(target); } catch(IOException ignored) { }
                    }
                });
            long id=keys.getKey().longValue();
            vision.queue(id,itemId);
            return new ImageResponse(id,"/api/v1/items/"+itemId+"/images/"+id);
        } catch(Exception e) {
            Files.deleteIfExists(target);throw e;
        }
    }

    @GetMapping("/{imageId}")
    public ResponseEntity<byte[]> content(@PathVariable long itemId,@PathVariable long imageId) throws IOException {
        requireVisible(itemId);
        var keys=jdbc.queryForList("SELECT storage_key FROM item_images WHERE id=? AND item_id=?",String.class,imageId,itemId);
        if(keys.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        Path file=root.resolve(keys.getFirst()).normalize();
        if(!file.startsWith(root) || !Files.isRegularFile(file)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).header("X-Content-Type-Options","nosniff")
                .cacheControl(CacheControl.noStore()).body(Files.readAllBytes(file));
    }

    @DeleteMapping("/{imageId}")
    @Transactional
    public ResponseEntity<Void> delete(@PathVariable long itemId,@PathVariable long imageId,
            @AuthenticationPrincipal AccountPrincipal user) throws IOException {
        lifecycle.lockOwnedOpen(itemId,user.id());
        var keys=jdbc.queryForList("SELECT storage_key FROM item_images WHERE id=? AND item_id=?",String.class,imageId,itemId);
        if(keys.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        jdbc.update("DELETE FROM item_images WHERE id=? AND item_id=?",imageId,itemId);
        Path file=root.resolve(keys.getFirst()).normalize();
        if(file.startsWith(root)) org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
            new org.springframework.transaction.support.TransactionSynchronization() {
                @Override public void afterCommit() { try { Files.deleteIfExists(file); } catch(IOException ignored) { } }
            });
        return ResponseEntity.noContent().build();
    }
}

