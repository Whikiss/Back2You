package cn.edu.lostfound.item;

import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class ItemRepository {
    private static final RowMapper<ItemResponse> ITEM_MAPPER = (rs, row) -> {
        var occurred = rs.getObject("occurred_at", java.time.LocalDateTime.class);
        return new ItemResponse(rs.getLong("id"),
                ItemType.valueOf(rs.getString("item_type")), rs.getString("status"),
                rs.getString("title"), rs.getString("description"), rs.getString("category"),
                rs.getString("location_text"), occurred,
                rs.getObject("created_at", java.time.LocalDateTime.class));
    };

    private final JdbcTemplate jdbc;

    public ItemRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public ItemResponse create(long ownerId, CreateItemRequest request) {
        var keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO items (owner_user_id, item_type, status, title, description, category, location_text, occurred_at) "
                            + "VALUES (?, ?, 'OPEN', ?, ?, ?, ?, ?)",
                    new String[] { "id" });
            statement.setLong(1, ownerId);
            statement.setString(2, request.type().name());
            statement.setString(3, request.title().trim());
            statement.setString(4, request.description().trim());
            statement.setString(5, request.category().trim());
            statement.setString(6, request.location().trim());
            statement.setObject(7, request.occurredAt());
            return statement;
        }, keyHolder);
        long id = keyHolder.getKey().longValue();
        return findById(id).orElseThrow();
    }

    public List<ItemResponse> findOpen() {
        return jdbc.query("SELECT * FROM items WHERE hidden = FALSE AND status = 'OPEN' ORDER BY created_at DESC, id DESC", ITEM_MAPPER);
    }

    public ItemPageResponse searchOpen(ItemType type, String category, String query, int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE hidden = FALSE AND status = 'OPEN'");
        List<Object> parameters = new ArrayList<>();
        if (type != null) {
            where.append(" AND item_type = ?");
            parameters.add(type.name());
        }
        if (category != null && !category.isBlank()) {
            where.append(" AND category = ?");
            parameters.add(category.trim());
        }
        if (query != null && !query.isBlank()) {
            where.append(" AND (LOWER(title) LIKE ? OR LOWER(description) LIKE ? "
                    + "OR LOWER(category) LIKE ? OR LOWER(location_text) LIKE ?)");
            String pattern = "%" + query.trim().toLowerCase(java.util.Locale.ROOT) + "%";
            parameters.add(pattern);
            parameters.add(pattern);
            parameters.add(pattern);
            parameters.add(pattern);
        }
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM items" + where, Long.class, parameters.toArray());
        List<Object> pageParameters = new ArrayList<>(parameters);
        pageParameters.add(size);
        pageParameters.add((long) page * size);
        List<ItemResponse> content = jdbc.query("SELECT * FROM items" + where
                        + " ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?",
                ITEM_MAPPER, pageParameters.toArray());
        long count = total == null ? 0 : total;
        int pages = (int) ((count + size - 1) / size);
        return new ItemPageResponse(content, page, size, count, pages);
    }

    public List<ItemResponse> findOpenOppositeType(ItemType type, long excludedId) {
        return jdbc.query("SELECT * FROM items WHERE hidden = FALSE AND status = 'OPEN' AND item_type <> ? AND id <> ? "
                        + "ORDER BY created_at DESC, id DESC LIMIT 200",
                ITEM_MAPPER, type.name(), excludedId);
    }

    public List<ItemResponse> findByOwner(long ownerId) {
        return jdbc.query("SELECT * FROM items WHERE owner_user_id = ? ORDER BY created_at DESC, id DESC",
                ITEM_MAPPER, ownerId);
    }

    public Optional<ItemResponse> findById(long id) {
        return jdbc.query("SELECT * FROM items WHERE id = ? AND hidden = FALSE", ITEM_MAPPER, id).stream().findFirst();
    }

    public boolean closeIfOwned(long id, long ownerId) {
        return jdbc.update("UPDATE items SET status = 'CLOSED' WHERE id = ? AND owner_user_id = ? AND status = 'OPEN'",
                id, ownerId) == 1;
    }
}
