package com.promptguard.dto;

import org.springframework.data.domain.Page;

import java.util.List;

/**
 * One page of results:
 * <pre>{ "content": [...], "page": 0, "size": 20, "totalElements": 135, "totalPages": 7 }</pre>
 *
 * <p>Why not return Spring's {@code Page} directly? Its JSON shape is an internal detail that
 * can change between Spring versions (Spring even logs a warning if you do). Our own record
 * gives clients a stable format.
 *
 * <p>{@code <T>} makes this a GENERIC record: the same class works for any content type,
 * {@code PageResponse<AuditLogResponse>}, {@code PageResponse<UserResponse>}...
 */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    /** {@code <T>} before the return type declares the method's own type parameter. */
    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(page.getContent(), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages());
    }
}
