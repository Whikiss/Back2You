package cn.edu.lostfound.claim;

import java.net.URI;
import java.util.List;

import cn.edu.lostfound.auth.AccountPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class ClaimController {
    private final ClaimRepository claims;
    private final ClaimService claimService;

    public ClaimController(ClaimRepository claims, ClaimService claimService) {
        this.claims = claims;
        this.claimService = claimService;
    }

    @PostMapping("/api/v1/items/{itemId}/claims")
    public ResponseEntity<ClaimResponse> create(@PathVariable long itemId,
            @AuthenticationPrincipal AccountPrincipal account, @Valid @RequestBody ClaimRequest request) {
        ClaimResponse created = claimService.create(itemId, account.id(), request.proofText());
        return ResponseEntity.created(URI.create("/api/v1/claims/" + created.id())).body(created);
    }

    @GetMapping("/api/v1/items/{itemId}/claims")
    public List<ClaimResponse> forOwner(@PathVariable long itemId, @AuthenticationPrincipal AccountPrincipal account) {
        var item = claims.findItem(itemId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (item.ownerId() != account.id()) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return claims.findForOwner(itemId);
    }

    @PostMapping("/api/v1/claims/{claimId}/cancel")
    public ClaimResponse cancel(@PathVariable long claimId, @AuthenticationPrincipal AccountPrincipal account) {
        return claimService.cancel(claimId,account.id());
    }
    @PostMapping("/api/v1/claims/{claimId}/proof")
    public ClaimResponse proof(@PathVariable long claimId, @AuthenticationPrincipal AccountPrincipal account,
            @Valid @RequestBody ClaimRequest request) { return claimService.proof(claimId,account.id(),request.proofText()); }

    @GetMapping("/api/v1/claims/mine")
    public List<ClaimResponse> mine(@AuthenticationPrincipal AccountPrincipal account) {
        return claims.findForClaimant(account.id());
    }

    @PostMapping("/api/v1/claims/{claimId}/decision")
    public ClaimResponse decide(@PathVariable long claimId, @AuthenticationPrincipal AccountPrincipal account,
            @Valid @RequestBody ClaimDecisionRequest request) {
        return claimService.decide(claimId, account.id(), request.approve());
    }

    @PostMapping("/api/v1/claims/{claimId}/confirm")
    public ClaimResponse confirm(@PathVariable long claimId, @AuthenticationPrincipal AccountPrincipal account) {
        return claimService.confirm(claimId, account.id());
    }
}
