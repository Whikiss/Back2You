package cn.edu.lostfound.claim;

import cn.edu.lostfound.notification.NotificationService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ClaimService {
    private final ClaimRepository claims;
    private final JdbcTemplate jdbc;
    private final NotificationService notices;
    public ClaimService(ClaimRepository claims, JdbcTemplate jdbc, NotificationService notices) {
        this.claims=claims;this.jdbc=jdbc;this.notices=notices;
    }

    private void lockItem(long id) {
        if(jdbc.queryForList("SELECT id FROM items WHERE id=? FOR UPDATE",id).isEmpty())
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Item not found");
    }
    private ClaimRepository.ClaimData lockedClaim(long id) {
        var initial=findClaim(id);
        lockItem(initial.itemId());
        return findClaim(id);
    }

    @Transactional
    public ClaimResponse create(long itemId,long claimantId,String proofText) {
        lockItem(itemId);
        var item=claims.findItem(itemId).orElseThrow();
        boolean hidden=Boolean.TRUE.equals(jdbc.queryForObject("SELECT hidden FROM items WHERE id=?",Boolean.class,itemId));
        if(hidden || !"FOUND".equals(item.type()) || !"OPEN".equals(item.status()) || item.ownerId()==claimantId)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"This item cannot accept a claim");
        try {
            long id=claims.create(itemId,claimantId,proofText);
            notices.add(item.ownerId(),"claim-new-"+id,"收到认领申请","有人申请认领你发布的物品，请登录后核对私密特征。",itemId);
            return findClaim(id).response();
        } catch(DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,"You have already submitted a claim");
        }
    }

    @Transactional
    public ClaimResponse decide(long id,long owner,boolean approve) {
        var claim=lockedClaim(id);
        if(claim.ownerId()!=owner) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if(!"PENDING".equals(claim.status())) throw new ResponseStatusException(HttpStatus.CONFLICT,"Claim is no longer pending");
        var item=claims.findItem(claim.itemId()).orElseThrow();
        if(!"OPEN".equals(item.status()) || Boolean.TRUE.equals(jdbc.queryForObject("SELECT hidden FROM items WHERE id=?",Boolean.class,claim.itemId())))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Item is no longer available");
        if(approve && claims.reserveFoundItem(claim.itemId())!=1)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Item is no longer available");
        if(claims.decide(id,approve)!=1) throw new ResponseStatusException(HttpStatus.CONFLICT,"Claim changed concurrently");
        if(approve) {
            var other=jdbc.queryForList("SELECT id,claimant_user_id FROM claims WHERE item_id=? AND id<>? AND status='PENDING'",claim.itemId(),id);
            jdbc.update("UPDATE claims SET status='REJECTED' WHERE item_id=? AND id<>? AND status='PENDING'",claim.itemId(),id);
            for(var c:other) notices.add(((Number)c.get("claimant_user_id")).longValue(),"claim-decision-"+c.get("id"),
                    "认领申请未通过","该物品已有其他申请通过审核。",claim.itemId());
        }
        notices.add(claim.claimantId(),"claim-decision-"+id,approve?"认领申请已通过":"认领申请未通过",
                approve?"现在可在认领记录中查看双方联系方式并协商交接。":"请继续寻找其他相关物品。",claim.itemId());
        return findClaim(id).response();
    }

    @Transactional
    public ClaimResponse confirm(long id,long actor) {
        var claim=lockedClaim(id);
        requireParty(claim,actor);
        if("COMPLETED".equals(claim.status())) return claim.response();
        if(!"APPROVED".equals(claim.status())) throw new ResponseStatusException(HttpStatus.CONFLICT,"Claim is not ready for handover");
        claims.confirm(id,claim.ownerId()==actor);
        if(claims.completeIfConfirmed(id)) {
            claims.markReturned(claim.itemId());
            for(long user:new long[]{claim.ownerId(),claim.claimantId()})
                notices.add(user,"claim-complete-"+id,"物品归还已完成","双方均已确认交接，招领信息已标记为已归还。",claim.itemId());
        }
        return findClaim(id).response();
    }

    @Transactional
    public ClaimResponse cancel(long id,long actor) {
        var claim=lockedClaim(id);
        requireParty(claim,actor);
        if("CANCELED".equals(claim.status())) return claim.response();
        if(!"PENDING".equals(claim.status()) && !"APPROVED".equals(claim.status()))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Claim cannot be canceled");
        if(claim.ownerConfirmed() || claim.claimantConfirmed())
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Handover has already been confirmed");
        if("PENDING".equals(claim.status()) && actor!=claim.claimantId())
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        jdbc.update("UPDATE claims SET status='CANCELED' WHERE id=?",id);
        if("APPROVED".equals(claim.status())) {
            jdbc.update("UPDATE items SET status='OPEN' WHERE id=? AND status='IN_PROGRESS'",claim.itemId());
            jdbc.update("INSERT INTO match_jobs(item_id) VALUES (?)",claim.itemId());
        }
        notices.add(actor==claim.ownerId()?claim.claimantId():claim.ownerId(),"claim-cancel-"+id,
                "认领申请已取消","本次认领已取消，双方联系方式不再显示。",claim.itemId());
        return findClaim(id).response();
    }

    @Transactional
    public ClaimResponse proof(long id,long actor,String text) {
        var claim=lockedClaim(id);
        if(claim.claimantId()!=actor) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if(!"PENDING".equals(claim.status())) throw new ResponseStatusException(HttpStatus.CONFLICT,"Claim is no longer pending");
        jdbc.update("UPDATE claims SET proof_text=? WHERE id=?",text.trim(),id);
        return findClaim(id).response();
    }

    public ClaimRepository.ClaimData findClaim(long id) {
        return claims.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Claim not found"));
    }
    public void requireParty(ClaimRepository.ClaimData claim,long actor) {
        if(claim.ownerId()!=actor && claim.claimantId()!=actor) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
}

