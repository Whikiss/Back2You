package cn.edu.lostfound.auth;

import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class AdminBootstrap implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final String username,password;
    public AdminBootstrap(JdbcTemplate jdbc,PasswordEncoder encoder,
            @Value("${ADMIN_USERNAME:}") String username,@Value("${ADMIN_PASSWORD:}") String password) {
        this.jdbc=jdbc;this.encoder=encoder;this.username=username;this.password=password;
    }
    @Override public void run(ApplicationArguments args) {
        if(username.isBlank() && password.isBlank()) return;
        if(!username.matches("[A-Za-z0-9_]{3,50}") || password.length()<10 || password.getBytes(StandardCharsets.UTF_8).length>72)
            throw new IllegalArgumentException("Invalid administrator credentials");
        var rows=jdbc.queryForList("SELECT role FROM users WHERE username=?",String.class,username);
        if(rows.isEmpty()) jdbc.update("INSERT INTO users(username,password_hash,display_name,role,status) VALUES (?,?,?,'ADMIN','ACTIVE')",
                username,encoder.encode(password),"管理员");
        else if(!"ADMIN".equals(rows.getFirst())) throw new IllegalStateException("Administrator username already belongs to a user");
    }
}

