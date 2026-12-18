package cn.edu.lostfound.claim;

import java.time.LocalDateTime;

public record ClaimResponse(long id, long itemId, String status, String proofText,
        boolean ownerConfirmed, boolean claimantConfirmed, LocalDateTime createdAt) {}
