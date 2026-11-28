package com.promptguard.service;

import com.promptguard.detection.detectors.KeywordDetector;
import com.promptguard.dto.KeywordResponse;
import com.promptguard.entity.CustomKeyword;
import com.promptguard.exception.DuplicateResourceException;
import com.promptguard.exception.ResourceNotFoundException;
import com.promptguard.repository.CustomKeywordRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Manage custom keywords. After every change the detector's cached pattern is rebuilt,
 * so new keywords protect the very next prompt with no restart.
 *
 * <p>Known limitation: with several server instances, only the instance that handled the change
 * refreshes immediately. A shared cache or a periodic refresh would fix that (Phase 5).
 */
@Service
public class KeywordService {

    private final CustomKeywordRepository repository;
    private final KeywordDetector keywordDetector;

    public KeywordService(CustomKeywordRepository repository, KeywordDetector keywordDetector) {
        this.repository = repository;
        this.keywordDetector = keywordDetector;
    }

    @Transactional(readOnly = true)
    public List<KeywordResponse> list() {
        return repository.findAllByOrderByKeywordAsc().stream().map(KeywordResponse::from).toList();
    }

    /**
     * saveAndFlush: write NOW, so a duplicate hits the database's unique index inside this method
     * (and the refresh below reads the new row).
     */
    @Transactional
    public KeywordResponse add(String keyword) {
        String cleaned = keyword.trim();
        if (repository.existsByKeywordIgnoreCase(cleaned)) {
            throw new DuplicateResourceException("Keyword '" + cleaned + "' already exists");
        }
        CustomKeyword saved = repository.saveAndFlush(new CustomKeyword(cleaned));
        keywordDetector.refresh();
        return KeywordResponse.from(saved);
    }

    @Transactional
    public void delete(Long id) {
        if (!repository.existsById(id)) {
            throw new ResourceNotFoundException("Keyword", id);
        }
        repository.deleteById(id);
        repository.flush();
        keywordDetector.refresh();
    }
}
