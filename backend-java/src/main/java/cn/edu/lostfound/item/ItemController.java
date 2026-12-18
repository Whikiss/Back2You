package cn.edu.lostfound.item;

import java.net.URI;
import java.util.List;

import cn.edu.lostfound.auth.AccountPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/items")
public class ItemController {
    private final ItemRepository items;
    private final ItemLifecycleService lifecycle;

    public ItemController(ItemRepository items, ItemLifecycleService lifecycle) { this.items = items; this.lifecycle=lifecycle; }

    @GetMapping
    public List<ItemResponse> listOpen() { return items.findOpen(); }

    @GetMapping("/search")
    public ItemPageResponse searchOpen(
            @RequestParam(required = false) ItemType type,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "page must be >= 0 and size must be 1..100");
        }
        if (category != null && category.length() > 80) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "category is too long");
        }
        if (q != null && q.length() > 120) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "search query is too long");
        }
        return items.searchOpen(type, category, q, page, size);
    }

    @GetMapping("/mine")
    public List<ItemResponse> listMine(@AuthenticationPrincipal AccountPrincipal account) {
        return items.findByOwner(account.id());
    }

    @GetMapping("/{id}")
    public ItemResponse get(@PathVariable long id) {
        return items.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @PostMapping
    public ResponseEntity<ItemResponse> create(@AuthenticationPrincipal AccountPrincipal account,
            @Valid @RequestBody CreateItemRequest request) {
        ItemResponse created = lifecycle.create(account.id(), request);
        return ResponseEntity.created(URI.create("/api/v1/items/" + created.id())).body(created);
    }

    @org.springframework.web.bind.annotation.PutMapping("/{id}")
    public ItemResponse edit(@PathVariable long id, @AuthenticationPrincipal AccountPrincipal account,
            @Valid @RequestBody CreateItemRequest request) { return lifecycle.edit(id,account.id(),request); }

    @PostMapping("/{id}/close")
    public ResponseEntity<Void> close(@PathVariable long id, @AuthenticationPrincipal AccountPrincipal account) {
        lifecycle.close(id,account.id());
        return ResponseEntity.noContent().build();
    }
}
