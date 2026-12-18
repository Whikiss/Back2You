package cn.edu.lostfound.item;

import java.time.LocalDateTime;

public record ItemResponse(long id, ItemType type, String status, String title,
        String description, String category, String location, LocalDateTime occurredAt, LocalDateTime createdAt) {}
