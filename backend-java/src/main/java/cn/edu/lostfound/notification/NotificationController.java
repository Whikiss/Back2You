package cn.edu.lostfound.notification;

import cn.edu.lostfound.auth.AccountPrincipal;
import java.util.List;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {
    private final NotificationService service;
    public NotificationController(NotificationService service) { this.service = service; }
    @GetMapping
    public List<Map<String,Object>> list(@AuthenticationPrincipal AccountPrincipal user,
            @RequestParam(defaultValue="2147483647") int before,
            @RequestParam(defaultValue="30") int size) {
        if (size < 1 || size > 100 || before < 1) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return service.list(user.id(),before,size);
    }
    @PostMapping("/{id}/read")
    public void read(@AuthenticationPrincipal AccountPrincipal user, @PathVariable long id) { service.read(user.id(),id); }
}

