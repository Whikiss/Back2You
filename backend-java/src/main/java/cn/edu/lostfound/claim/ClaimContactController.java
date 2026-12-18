package cn.edu.lostfound.claim;

import cn.edu.lostfound.auth.AccountPrincipal;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/claims")
public class ClaimContactController {
    private final ClaimService claims;
    private final JdbcTemplate jdbc;
    public ClaimContactController(ClaimService claims,JdbcTemplate jdbc) { this.claims=claims;this.jdbc=jdbc; }
    @GetMapping("/{id}/contacts")
    public Map<String,Object> contacts(@PathVariable long id,@AuthenticationPrincipal AccountPrincipal user) {
        var claim=claims.findClaim(id);
        claims.requireParty(claim,user.id());
        if(!"APPROVED".equals(claim.status()) && !"COMPLETED".equals(claim.status()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Contacts are only available after approval");
        return Map.of("owner",contact(claim.ownerId()),"claimant",contact(claim.claimantId()));
    }
    private Map<String,Object> contact(long user) {
        return cn.edu.lostfound.common.SqlRows.query(jdbc,"SELECT display_name,email,contact_text FROM users WHERE id=?",user).getFirst();
    }
}

