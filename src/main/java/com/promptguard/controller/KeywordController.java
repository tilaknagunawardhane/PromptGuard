package com.promptguard.controller;

import com.promptguard.dto.KeywordRequest;
import com.promptguard.dto.KeywordResponse;
import com.promptguard.service.KeywordService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Custom sensitive keywords. COMPLIANCE_OFFICER and ADMIN.
 * <pre>
 *   GET    /api/v1/keywords          list
 *   POST   /api/v1/keywords          add     → 201
 *   DELETE /api/v1/keywords/{id}     remove  → 204 No Content
 * </pre>
 * What happens to a found keyword is set by the CUSTOM_KEYWORD policy rule (default: MASK).
 */
@RestController
@RequestMapping("/api/v1/keywords")
public class KeywordController {

    private final KeywordService keywordService;

    public KeywordController(KeywordService keywordService) {
        this.keywordService = keywordService;
    }

    @GetMapping
    public List<KeywordResponse> list() {
        return keywordService.list();
    }

    @PostMapping
    public ResponseEntity<KeywordResponse> add(@Valid @RequestBody KeywordRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(keywordService.add(request.keyword()));
    }

    /** 204 No Content: success, and there's nothing to send back. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        keywordService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
