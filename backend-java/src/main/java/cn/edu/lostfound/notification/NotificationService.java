package cn.edu.lostfound.notification;

import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class NotificationService {
    private final JdbcTemplate jdbc;
    public NotificationService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public void add(long userId, String key, String title, String body, Long itemId) {
        // IGNORE makes retries idempotent on the per-user event key.
        jdbc.update("INSERT IGNORE INTO notifications(user_id,event_key,title,body,item_id) VALUES (?,?,?,?,?)",
                userId,key,title,body,itemId);
    }

    public List<Map<String,Object>> list(long userId, int before, int size) {
        return cn.edu.lostfound.common.SqlRows.query(jdbc,"SELECT id,title,body,item_id AS item_id,is_read AS is_read,mail_status AS mail_status,created_at AS created_at "
                + "FROM notifications WHERE user_id=? AND id<? ORDER BY id DESC LIMIT ?", userId,before,size);
    }

    public void read(long userId, long id) {
        jdbc.update("UPDATE notifications SET is_read=TRUE WHERE id=? AND user_id=?",id,userId);
    }
}

