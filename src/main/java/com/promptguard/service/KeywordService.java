package com.promptguard.service;

import com.promptguard.dto.KeywordResponse;
import com.promptguard.entity.CustomKeyword;
import com.promptguard.exception.DuplicateResourceException;
import com.promptguard.exception.ResourceNotFoundException;
import com.promptguard.repository.CustomKeywordRepository;
import com.promptguard.sync.KeywordsChangedEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Manage custom keywords.
 *
 * <p>After every change we publish a {@link KeywordsChangedEvent}. KeywordChangeListener then,
 * after the transaction commits, refreshes this instance's detector and tells the other instances
 * through Redis. This service doesn't need to know any of that (Phase 4 called the detector
 * directly; Phase 5 decoupled it with an event).
 */
@Service
public class KeywordService {

    private final CustomKeywordRepository repository;
    private final ApplicationEventPublisher events;

    public KeywordService(CustomKeywordRepository repository, ApplicationEventPublisher events) {
        this.repository = repository;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public List<KeywordResponse> list() {
        return repository.findAllByOrderByKeywordAsc().stream().map(KeywordResponse::from).toList();
    }

    /** saveAndFlush: write NOW, so a duplicate hits the database's unique index inside this method. */
    @Transactional
    public KeywordResponse add(String keyword) {
        String cleaned = keyword.trim();
        if (repository.existsByKeywordIgnoreCase(cleaned)) {
            throw new DuplicateResourceException("Keyword '" + cleaned + "' already exists");
        }
        CustomKeyword saved = repository.saveAndFlush(new CustomKeyword(cleaned));
        events.publishEvent(new KeywordsChangedEvent());
        return KeywordResponse.from(saved);
    }

    @Transactional
    public void delete(Long id) {
        if (!repository.existsById(id)) {
            throw new ResourceNotFoundException("Keyword", id);
        }
        repository.deleteById(id);
        events.publishEvent(new KeywordsChangedEvent());
    }
}
