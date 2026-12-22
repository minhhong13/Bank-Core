package vn.bankcore.readapi.dto;

import java.util.List;

public record PageResponse<T>(List<T> items, int page, int size, long total) {
    public PageResponse {
        if (items == null || page < 0 || size < 1 || total < 0 || items.size() > size) {
            throw new IllegalArgumentException("Invalid page response metadata.");
        }
        items = List.copyOf(items);
    }
}
