package cn.edu.lostfound.admin;

import cn.edu.lostfound.auth.AccountPrincipal;
import cn.edu.lostfound.item.ItemRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class ReportController {
    private final JdbcTemplate jdbc;
    private final ItemRepository items;
    public ReportController(JdbcTemplate jdbc,ItemRepository items) { this.jdbc=jdbc;this.items=items; }
    public record ReportRequest(@NotBlank @Size(max=2000) String reason) {}
    @PostMapping("/api/v1/items/{id}/reports")
    @ResponseStatus(HttpStatus.CREATED)
    public void report(@PathVariable long id,@AuthenticationPrincipal AccountPrincipal user,@Valid @RequestBody ReportRequest request) {
        if(items.findById(id).isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        jdbc.update("INSERT INTO reports(item_id,reporter_id,reason) VALUES (?,?,?)",id,user.id(),request.reason().trim());
    }
}

