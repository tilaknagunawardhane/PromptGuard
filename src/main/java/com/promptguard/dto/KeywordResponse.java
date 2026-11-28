package com.promptguard.dto;

import com.promptguard.entity.CustomKeyword;

import java.time.Instant;

public record KeywordResponse(Long id, String keyword, Instant createdAt) {

    public static KeywordResponse from(CustomKeyword k) {
        return new KeywordResponse(k.getId(), k.getKeyword(), k.getCreatedAt());
    }
}
