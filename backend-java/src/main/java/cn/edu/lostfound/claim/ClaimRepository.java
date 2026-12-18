package cn.edu.lostfound.claim;

import java.sql.PreparedStatement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class ClaimRepository {
    public record ItemFacts(long ownerId, String type, String status) {}
    public record ClaimData(long id, long itemId, long ownerId, long claimantId, String status,
            String proofText, boolean ownerConfirmed, boolean claimantConfirmed, LocalDateTime createdAt) {
        ClaimResponse response() {
            return new ClaimResponse(id, itemId, status, proofText, ownerConfirmed, claimantConfirmed, createdAt);
        }
    }

    private final JdbcTemplate jdbc;

    public ClaimRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public Optional<ItemFacts> findItem(long itemId) {
        return jdbc.query("SELECT owner_user_id, item_type, status FROM items WHERE id = ?",
                (rs, row) -> new ItemFacts(rs.getLong("owner_user_id"), rs.getString("item_type"), rs.getString("status")), itemId)
                .stream().findFirst();
    }

    public long create(long itemId, long claimantId, String proofText) {
        var keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO claims (item_id, claimant_user_id, status, proof_text) VALUES (?, ?, 'PENDING', ?)",
                    new String[] { "id" });
            statement.setLong(1, itemId);
            statement.setLong(2, claimantId);
            statement.setString(3, proofText.trim());
            return statement;
        }, keys);
        return keys.getKey().longValue();
    }

    public Optional<ClaimData> findById(long id) {
        return jdbc.query("""
                SELECT c.id, c.item_id, i.owner_user_id, c.claimant_user_id, c.status, c.proof_text,
                       c.owner_confirmed, c.claimant_confirmed, c.created_at
                FROM claims c JOIN items i ON i.id = c.item_id WHERE c.id = ?
                """, (rs, row) -> mapClaim(rs.getLong("id"), rs.getLong("item_id"), rs.getLong("owner_user_id"),
                        rs.getLong("claimant_user_id"), rs.getString("status"), rs.getString("proof_text"),
                        rs.getBoolean("owner_confirmed"), rs.getBoolean("claimant_confirmed"),
                        rs.getTimestamp("created_at").toLocalDateTime()), id).stream().findFirst();
    }

    public List<ClaimResponse> findForOwner(long itemId) {
        return jdbc.query("""
                SELECT c.id, c.item_id, i.owner_user_id, c.claimant_user_id, c.status, c.proof_text,
                       c.owner_confirmed, c.claimant_confirmed, c.created_at
                FROM claims c JOIN items i ON i.id = c.item_id
                WHERE c.item_id = ? ORDER BY c.created_at DESC, c.id DESC
                """, (rs, row) -> mapClaim(rs.getLong("id"), rs.getLong("item_id"), rs.getLong("owner_user_id"),
                        rs.getLong("claimant_user_id"), rs.getString("status"), rs.getString("proof_text"),
                        rs.getBoolean("owner_confirmed"), rs.getBoolean("claimant_confirmed"),
                        rs.getTimestamp("created_at").toLocalDateTime()).response(), itemId);
    }

    public List<ClaimResponse> findForClaimant(long claimantId) {
        return jdbc.query("""
                SELECT c.id, c.item_id, i.owner_user_id, c.claimant_user_id, c.status, c.proof_text,
                       c.owner_confirmed, c.claimant_confirmed, c.created_at
                FROM claims c JOIN items i ON i.id = c.item_id
                WHERE c.claimant_user_id = ? ORDER BY c.created_at DESC, c.id DESC
                """, (rs, row) -> mapClaim(rs.getLong("id"), rs.getLong("item_id"), rs.getLong("owner_user_id"),
                        rs.getLong("claimant_user_id"), rs.getString("status"), rs.getString("proof_text"),
                        rs.getBoolean("owner_confirmed"), rs.getBoolean("claimant_confirmed"),
                        rs.getTimestamp("created_at").toLocalDateTime()).response(), claimantId);
    }

    private ClaimData mapClaim(long id, long itemId, long ownerId, long claimantId, String status, String proof,
            boolean ownerConfirmed, boolean claimantConfirmed, LocalDateTime created) {
        return new ClaimData(id, itemId, ownerId, claimantId, status, proof, ownerConfirmed, claimantConfirmed, created);
    }

    public int reserveFoundItem(long itemId) {
        return jdbc.update("UPDATE items SET status = 'IN_PROGRESS' WHERE id = ? AND item_type = 'FOUND' AND status = 'OPEN'", itemId);
    }

    public int decide(long claimId, boolean approve) {
        return jdbc.update("UPDATE claims SET status = ? WHERE id = ? AND status = 'PENDING'",
                approve ? "APPROVED" : "REJECTED", claimId);
    }

    public void confirm(long claimId, boolean owner) {
        String column = owner ? "owner_confirmed" : "claimant_confirmed";
        jdbc.update("UPDATE claims SET " + column + " = 1 WHERE id = ? AND status = 'APPROVED'", claimId);
    }

    public boolean completeIfConfirmed(long claimId) {
        return jdbc.update("UPDATE claims SET status = 'COMPLETED' "
                + "WHERE id = ? AND status = 'APPROVED' AND owner_confirmed = 1 AND claimant_confirmed = 1", claimId) == 1;
    }

    public void markReturned(long itemId) {
        jdbc.update("UPDATE items SET status = 'RETURNED' WHERE id = ? AND status = 'IN_PROGRESS'", itemId);
    }
}
