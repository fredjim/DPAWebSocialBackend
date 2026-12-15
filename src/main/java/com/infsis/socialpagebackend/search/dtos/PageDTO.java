package com.infsis.socialpagebackend.search.dtos;

import java.util.List;

/** Página de resultados de un tipo (posts o artículos). */
public record PageDTO<T>(List<T> items, int page, int size, long total, boolean hasMore) {

    public static <T> PageDTO<T> empty(int page, int size) {
        return new PageDTO<>(List.of(), page, size, 0, false);
    }
}
