package cn.edu.lostfound.auth;

import java.sql.PreparedStatement;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class AccountRepository {
    private static final RowMapper<AccountPrincipal> MAPPER = (rs, row) -> new AccountPrincipal(
            rs.getLong("id"), rs.getString("username"), rs.getString("password_hash"),
            rs.getString("role"), "ACTIVE".equals(rs.getString("status")));

    private final JdbcTemplate jdbc;

    public AccountRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<AccountPrincipal> findPrincipal(String username) {
        return jdbc.query("SELECT id, username, password_hash, role, status FROM users WHERE username = ?",
                MAPPER, username).stream().findFirst();
    }

    public AccountPrincipal create(String username, String email, String passwordHash, String displayName) {
        var keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO users (username, email, password_hash, display_name, role, status) "
                            + "VALUES (?, ?, ?, ?, 'USER', 'ACTIVE')",
                    new String[] { "id" });
            statement.setString(1, username);
            statement.setString(2, email);
            statement.setString(3, passwordHash);
            statement.setString(4, displayName);
            return statement;
        }, keyHolder);
        long id = keyHolder.getKey().longValue();
        return new AccountPrincipal(id, username, passwordHash, "USER", true);
    }
}
