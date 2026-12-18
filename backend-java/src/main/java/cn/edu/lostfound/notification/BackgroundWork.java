package cn.edu.lostfound.notification;

import cn.edu.lostfound.item.ItemRepository;
import cn.edu.lostfound.item.MatchingService;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.MimeMessageHelper;
import java.nio.file.Path;
import java.nio.file.Files;
import org.springframework.core.io.FileSystemResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;

@Component
@ConditionalOnProperty(name="back2you.workers.enabled",havingValue="true",matchIfMissing=true)
public class BackgroundWork {
    private final JdbcTemplate jdbc;
    private final MatchingService matching;
    private final ItemRepository items;
    private final NotificationService notices;
    private final JavaMailSender mail;
    private final TransactionTemplate tx;
    private final boolean mailEnabled;
    private final String from,publicUrl;
    private final Path uploadRoot;
    public BackgroundWork(JdbcTemplate jdbc,MatchingService matching,ItemRepository items,NotificationService notices,
            JavaMailSender mail,PlatformTransactionManager manager,
            @Value("${back2you.mail.enabled:false}") boolean mailEnabled,
            @Value("${back2you.mail.from:back2you@localhost}") String from,
            @Value("${back2you.public-url:http://localhost:5173}") String publicUrl,
            @Value("${UPLOAD_DIR:uploads}") String uploadRoot) {
        this.jdbc=jdbc;this.matching=matching;this.items=items;this.notices=notices;this.mail=mail;
        this.uploadRoot=Path.of(uploadRoot).toAbsolutePath().normalize();
        this.tx=new TransactionTemplate(manager);this.mailEnabled=mailEnabled;this.from=from;this.publicUrl=publicUrl;
    }

    @Scheduled(fixedDelayString="${back2you.workers.interval-ms:5000}",initialDelay=10000)
    public void matches() {
        var stale=java.sql.Timestamp.from(java.time.Instant.now().minusSeconds(300));
        jdbc.update("UPDATE match_jobs SET state='PENDING' WHERE state='PROCESSING' AND updated_at < ?",stale);
        jdbc.update("UPDATE notifications SET mail_status='PENDING' WHERE mail_status='SENDING' AND updated_at < ?",stale);
        runMatches();
    }

    public void runMatches() {
        var jobs=jdbc.queryForList("SELECT id,item_id FROM match_jobs WHERE state='PENDING' AND attempts<5 "
                +"AND updated_at<=CURRENT_TIMESTAMP ORDER BY id LIMIT 5");
        for(var job:jobs) {
            long id=((Number)job.get("id")).longValue(),itemId=((Number)job.get("item_id")).longValue();
            if(jdbc.update("UPDATE match_jobs SET state='PROCESSING',updated_at=CURRENT_TIMESTAMP WHERE id=? AND state='PENDING'",id)!=1) continue;
            try {
                var source=items.findById(itemId);
                if(source.isPresent() && "OPEN".equals(source.get().status())) {
                    var response=matching.findMatches(itemId);
                    if(!response.available()) throw new IllegalStateException("Algorithm unavailable");
                    tx.executeWithoutResult(status->{
                        for(var candidate:response.matches()) {
                            if(candidate.score()<0.75 || candidate.signals().getOrDefault("kind",0.0)<1
                                    || candidate.signals().getOrDefault("title",0.0)<0.45) continue;
                            long lostId=source.get().type().name().equals("LOST")?itemId:candidate.item().id();
                            long foundId=source.get().type().name().equals("FOUND")?itemId:candidate.item().id();
                            var lost=jdbc.queryForList("SELECT owner_user_id FROM items WHERE id=? AND status='OPEN' AND hidden=FALSE",lostId);
                            var found=items.findById(foundId);
                            if(lost.isEmpty() || found.isEmpty() || !"OPEN".equals(found.get().status())) continue;
                            long owner=((Number)lost.getFirst().get("owner_user_id")).longValue();
                            String text="可能有你丢失的物品："+found.get().title()+"\n地点："+found.get().location()
                                    +"\n特征："+found.get().description()+"\n请登录核对并申请认领，系统匹配不代表归属确认。"
                                    +"\n信息链接："+publicUrl+"/api/v1/items/"+foundId;
                            notices.add(owner,"match-"+lostId+"-"+foundId,"发现相似招领信息",text,foundId);
                        }
                        jdbc.update("UPDATE match_jobs SET state='DONE',updated_at=CURRENT_TIMESTAMP WHERE id=?",id);
                    });
                } else jdbc.update("UPDATE match_jobs SET state='DONE',updated_at=CURRENT_TIMESTAMP WHERE id=?",id);
            } catch(Exception e) {
                jdbc.update("UPDATE match_jobs SET state=CASE WHEN attempts>=4 THEN 'FAILED' ELSE 'PENDING' END,attempts=attempts+1,"
                        +"updated_at=? WHERE id=?",java.sql.Timestamp.from(java.time.Instant.now().plusSeconds(30)),id);
            }
        }
    }

    @Scheduled(fixedDelayString="${back2you.workers.interval-ms:5000}",initialDelay=15000)
    public void sendMail() {
        if(!mailEnabled) return;
        var pending=jdbc.queryForList("SELECT n.id,n.title,n.body,n.item_id,u.email FROM notifications n JOIN users u ON u.id=n.user_id "
                +"WHERE n.mail_status='PENDING' AND n.mail_attempts<5 AND n.updated_at<=CURRENT_TIMESTAMP ORDER BY n.id LIMIT 10");
        for(var n:pending) {
            long id=((Number)n.get("id")).longValue();
            if(jdbc.update("UPDATE notifications SET mail_status='SENDING',updated_at=CURRENT_TIMESTAMP WHERE id=? AND mail_status='PENDING'",id)!=1) continue;
            if(n.get("email")==null || n.get("email").toString().isBlank()) {
                jdbc.update("UPDATE notifications SET mail_status='SKIPPED' WHERE id=?",id);continue;
            }
            if(n.get("item_id")!=null && Boolean.TRUE.equals(jdbc.queryForObject("SELECT hidden FROM items WHERE id=?",Boolean.class,n.get("item_id")))) {
                jdbc.update("UPDATE notifications SET mail_status='SKIPPED' WHERE id=?",id);continue;
            }
            try {
                var msg=mail.createMimeMessage();
                var helper=new MimeMessageHelper(msg,true,"UTF-8");
                helper.setFrom(from);helper.setTo(n.get("email").toString());helper.setSubject("Back2You · "+n.get("title"));
                String text=n.get("body").toString()+"\n\n打开 Back2You："+publicUrl;
                String html="<p>"+org.springframework.web.util.HtmlUtils.htmlEscape(text).replace("\n","<br>")+"</p>";
                Path image=null;
                if(n.get("item_id")!=null) {
                    var keys=jdbc.queryForList("SELECT m.storage_key FROM item_images m JOIN items i ON i.id=m.item_id WHERE m.item_id=? AND i.hidden=FALSE ORDER BY m.id LIMIT 1",String.class,n.get("item_id"));
                    if(!keys.isEmpty()) {
                        Path candidate=uploadRoot.resolve(keys.getFirst()).normalize();
                        if(candidate.startsWith(uploadRoot) && Files.isRegularFile(candidate)) image=candidate;
                    }
                }
                if(image!=null) html+="<p><img src=\"cid:item-photo\" alt=\"物品照片\" style=\"max-width:480px\"></p>";
                helper.setText(text,html);
                if(image!=null) helper.addInline("item-photo",new FileSystemResource(image),"image/png");
                mail.send(msg);
                jdbc.update("UPDATE notifications SET mail_status='SENT',updated_at=CURRENT_TIMESTAMP WHERE id=?",id);
            } catch(Exception e) {
                jdbc.update("UPDATE notifications SET mail_status=CASE WHEN mail_attempts>=4 THEN 'FAILED' ELSE 'PENDING' END,mail_attempts=mail_attempts+1,"
                        +"updated_at=? WHERE id=?",java.sql.Timestamp.from(java.time.Instant.now().plusSeconds(30)),id);
            }
        }
    }
}

