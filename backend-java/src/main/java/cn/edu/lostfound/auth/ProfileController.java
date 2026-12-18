package cn.edu.lostfound.auth;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/profile")
public class ProfileController {
    private final JdbcTemplate jdbc;
    public ProfileController(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public record ProfileRequest(@NotBlank @Size(max=80) String displayName,
            @Email @Size(max=254) String email, @Size(max=255) String contactText) {}
    @GetMapping
    public Map<String,Object> get(@AuthenticationPrincipal AccountPrincipal user) {
        return cn.edu.lostfound.common.SqlRows.query(jdbc,"SELECT display_name,email,contact_text FROM users WHERE id=?",user.id()).getFirst();
    }
    @PutMapping
    public Map<String,Object> update(@AuthenticationPrincipal AccountPrincipal user, @Valid @RequestBody ProfileRequest request) {
        try {
            jdbc.update("UPDATE users SET display_name=?,email=?,contact_text=? WHERE id=?",
                    request.displayName().trim(), request.email()==null || request.email().isBlank() ? null : request.email().trim(),
                    request.contactText()==null ? "" : request.contactText().trim(), user.id());
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }
        return get(user);
    }
}

