package cn.edu.lostfound.item;

import java.time.LocalDateTime;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateItemRequest(
        @NotNull ItemType type,
        @NotBlank @Size(max = 120) String title,
        @NotBlank @Size(max = 5000) String description,
        @NotBlank @Size(max = 80) String category,
        @NotBlank @Size(max = 255) String location,
        LocalDateTime occurredAt) {}
