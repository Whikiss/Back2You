package cn.edu.lostfound.claim;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ClaimRequest(@NotBlank @Size(max = 2000) String proofText) {}
