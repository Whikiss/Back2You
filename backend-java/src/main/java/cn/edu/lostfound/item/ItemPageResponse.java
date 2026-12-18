package cn.edu.lostfound.item;

import java.util.List;

public record ItemPageResponse(List<ItemResponse> content, int page, int size,
        long totalElements, int totalPages) {}
