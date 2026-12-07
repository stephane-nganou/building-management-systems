package com.bms.common.paging;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.data.domain.Pageable;

/**
 * Which page of a list a client asks for: {@code ?limit=50&offset=100&sort=name,-createdAt}.
 * Bound from the query and validated, so a limit outside 1..200 or a negative
 * offset is a 422 {@code validation_error}; an absent one takes its default.
 */
public record PageQuery(
        @Min(1) @Max(PageQuery.MAX_LIMIT) Integer limit,
        @Min(0) Integer offset,
        String sort) {

    private static final int DEFAULT_LIMIT = 50;
    public static final int MAX_LIMIT = 200;

    public PageQuery {
        limit = limit == null ? DEFAULT_LIMIT : limit;
        offset = offset == null ? 0 : offset;
    }

    /** The page for a repository, in the order {@code sorting} reads from {@link #sort}. */
    public Pageable pageable(Sorting sorting) {
        return new OffsetPageable(offset, limit, sorting.sort(sort));
    }
}
