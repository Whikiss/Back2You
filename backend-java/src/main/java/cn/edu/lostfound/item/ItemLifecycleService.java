package cn.edu.lostfound.item;

import cn.edu.lostfound.notification.NotificationService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ItemLifecycleService {
    private final JdbcTemplate jdbc;
    private final ItemRepository items;
    private final NotificationService notices;
    public ItemLifecycleService(JdbcTemplate jdbc,ItemRepository items,NotificationService notices) {
        this.jdbc=jdbc;this.items=items;this.notices=notices;
    }
    public void enqueue(long itemId) { jdbc.update("INSERT INTO match_jobs(item_id) VALUES (?)",itemId); }

    @Transactional
    public ItemResponse create(long owner, CreateItemRequest request) {
        ItemResponse item=items.create(owner,request);
        enqueue(item.id());
        return item;
    }

    public void lockOwnedOpen(long id,long owner) {
        var rows=jdbc.queryForList("SELECT owner_user_id,status,hidden FROM items WHERE id=? FOR UPDATE",id);
        if(rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        var row=rows.getFirst();
        if(((Number)row.get("owner_user_id")).longValue()!=owner) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if(!"OPEN".equals(row.get("status")) || Boolean.TRUE.equals(row.get("hidden")))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Item is not open");
    }

    @Transactional
    public ItemResponse edit(long id,long owner,CreateItemRequest request) {
        lockOwnedOpen(id,owner);
        int pending=jdbc.queryForObject("SELECT COUNT(*) FROM claims WHERE item_id=? AND status='PENDING'",Integer.class,id);
        if(pending>0) throw new ResponseStatusException(HttpStatus.CONFLICT,"Resolve pending claims before editing");
        if(items.findById(id).orElseThrow().type()!=request.type())
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Item type cannot be changed");
        jdbc.update("UPDATE items SET title=?,description=?,category=?,location_text=?,occurred_at=? WHERE id=?",
                request.title().trim(),request.description().trim(),request.category().trim(),request.location().trim(),request.occurredAt(),id);
        enqueue(id);
        return items.findById(id).orElseThrow();
    }

    @Transactional
    public void close(long id,long owner) {
        lockOwnedOpen(id,owner);
        jdbc.update("UPDATE items SET status='CLOSED' WHERE id=?",id);
        var pending=jdbc.queryForList("SELECT id,claimant_user_id FROM claims WHERE item_id=? AND status='PENDING'",id);
        jdbc.update("UPDATE claims SET status='CANCELED' WHERE item_id=? AND status='PENDING'",id);
        for(var claim:pending) notices.add(((Number)claim.get("claimant_user_id")).longValue(),
                "claim-closed-"+claim.get("id"),"认领申请已结束","发布者已关闭该物品的信息。",id);
    }
}

