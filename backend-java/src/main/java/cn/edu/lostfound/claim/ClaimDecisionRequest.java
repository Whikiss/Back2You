package cn.edu.lostfound.claim;

import jakarta.validation.constraints.NotNull;

public record ClaimDecisionRequest(@NotNull Boolean approve) {}
