package cn.edu.lostfound.admin;

import cn.edu.lostfound.auth.AccountPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {
    private final JdbcTemplate jdbc;
    public AdminController(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public record VisibilityRequest(boolean hidden,@NotBlank @Size(max=1000) String reason) {}
    public record ResolutionRequest(@NotBlank @Size(max=1000) String resolution) {}
    public record UserStatusRequest(boolean disabled,@NotBlank @Size(max=1000) String reason) {}

    @GetMapping("/items")
    public List<Map<String,Object>> items(@RequestParam(defaultValue="0") long before) {
        return cn.edu.lostfound.common.SqlRows.query(jdbc,"SELECT id,title,item_type AS type,status,hidden,owner_user_id AS owner_id FROM items "
                +"WHERE (?=0 OR id<?) ORDER BY id DESC LIMIT 50",before,before);
    }
    @PostMapping("/items/{id}/visibility")
    @Transactional
    public void visibility(@PathVariable long id,@AuthenticationPrincipal AccountPrincipal actor,
            @Valid @RequestBody VisibilityRequest request) {
        if(jdbc.queryForList("SELECT id FROM items WHERE id=? FOR UPDATE",id).isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        jdbc.update("UPDATE items SET hidden=? WHERE id=?",request.hidden(),id);
        audit(actor.id(),request.hidden()?"HIDE_ITEM":"RESTORE_ITEM",id,request.reason());
        if(!request.hidden()) jdbc.update("INSERT INTO match_jobs(item_id) VALUES (?)",id);
    }
    @GetMapping("/reports")
    public List<Map<String,Object>> reports(@RequestParam(defaultValue="0") long before) {
        return cn.edu.lostfound.common.SqlRows.query(jdbc,"SELECT * FROM reports WHERE (?=0 OR id<?) ORDER BY id DESC LIMIT 50",before,before);
    }
    @PostMapping("/reports/{id}/resolve")
    @Transactional
    public void resolve(@PathVariable long id,@AuthenticationPrincipal AccountPrincipal actor,@Valid @RequestBody ResolutionRequest request) {
        if(jdbc.update("UPDATE reports SET status='RESOLVED',resolution=? WHERE id=? AND status='PENDING'",request.resolution(),id)!=1)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Report is missing or resolved");
        audit(actor.id(),"RESOLVE_REPORT",id,request.resolution());
    }
    @GetMapping("/users")
    public List<Map<String,Object>> users(@RequestParam(defaultValue="0") long before) {
        return cn.edu.lostfound.common.SqlRows.query(jdbc,"SELECT id,username,display_name AS display_name,role,status FROM users WHERE (?=0 OR id<?) ORDER BY id DESC LIMIT 50",before,before);
    }
    @PostMapping("/users/{id}/status")
    @Transactional
    public void userStatus(@PathVariable long id,@AuthenticationPrincipal AccountPrincipal actor,@Valid @RequestBody UserStatusRequest request) {
        if(id==actor.id()) throw new ResponseStatusException(HttpStatus.CONFLICT,"Cannot disable own account");
        var users=jdbc.queryForList("SELECT role FROM users WHERE id=? FOR UPDATE",id);
        if(users.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if("ADMIN".equals(users.getFirst().get("role"))) throw new ResponseStatusException(HttpStatus.CONFLICT,"Cannot disable administrator");
        jdbc.update("UPDATE users SET status=? WHERE id=?",request.disabled()?"DISABLED":"ACTIVE",id);
        audit(actor.id(),request.disabled()?"DISABLE_USER":"ENABLE_USER",id,request.reason());
    }
    @GetMapping("/audit")
    public List<Map<String,Object>> auditList(@RequestParam(defaultValue="0") long before) {
        return cn.edu.lostfound.common.SqlRows.query(jdbc,"SELECT * FROM audit_logs WHERE (?=0 OR id<?) ORDER BY id DESC LIMIT 50",before,before);
    }
    @GetMapping("/jobs")
    public Map<String,Object> jobs() {
        return Map.of("matching",cn.edu.lostfound.common.SqlRows.query(jdbc,"SELECT state,COUNT(*) AS total FROM match_jobs GROUP BY state"),
                "mail",cn.edu.lostfound.common.SqlRows.query(jdbc,"SELECT mail_status,COUNT(*) AS total FROM notifications GROUP BY mail_status"),
                "vision",cn.edu.lostfound.common.SqlRows.query(jdbc,"SELECT status AS state,COUNT(*) AS total FROM item_vision_features GROUP BY status"));
    }
    @PostMapping("/jobs/retry")
    @Transactional
    public void retry(@AuthenticationPrincipal AccountPrincipal actor,@Valid @RequestBody ResolutionRequest request) {
        jdbc.update("UPDATE match_jobs SET attempts=0,state='PENDING',updated_at=CURRENT_TIMESTAMP WHERE state='FAILED'");
        jdbc.update("UPDATE notifications SET mail_attempts=0,mail_status='PENDING',updated_at=CURRENT_TIMESTAMP WHERE mail_status='FAILED'");
        jdbc.update("UPDATE item_vision_features SET attempts=0,status='PENDING',updated_at=CURRENT_TIMESTAMP WHERE status='FAILED'");
        audit(actor.id(),"RETRY_FAILED_JOBS",0,request.resolution());
    }
    private void audit(long actor,String action,long target,String reason) {
        jdbc.update("INSERT INTO audit_logs(actor_id,action,target_id,reason) VALUES (?,?,?,?)",actor,action,target,reason.trim());
    }
}

