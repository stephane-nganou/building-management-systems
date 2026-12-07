package com.bms.common.paging;

import java.util.List;
import java.util.function.Function;

import org.springframework.data.domain.Page;

/**
 * The one shape of every list the API answers, the siblings' own:
 * {@code {"items": [...], "total": 1234, "limit": 50, "offset": 100}}.
 * The total rides in the body, so a pager needs no second request.
 */
public record Paged<T>(List<T> items, long total, int limit, long offset) {

    /** A page a repository read, its rows mapped to what the API sends. */
    public static <E, T> Paged<T> of(Page<E> page, Function<E, T> map) {
        return new Paged<>(page.getContent().stream().map(map).toList(), page.getTotalElements(),
                page.getPageable().getPageSize(), page.getPageable().getOffset());
    }

    /** A page cut from a whole list already in memory, in its order. */
    public static <T> Paged<T> of(List<T> sorted, PageQuery query) {
        int from = Math.min(query.offset(), sorted.size());
        int to = Math.min(from + query.limit(), sorted.size());
        return new Paged<>(sorted.subList(from, to), sorted.size(), query.limit(), query.offset());
    }
}
