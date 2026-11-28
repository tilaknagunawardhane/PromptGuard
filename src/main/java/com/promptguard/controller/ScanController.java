package com.promptguard.controller;

import com.promptguard.dto.ScanRequest;
import com.promptguard.dto.ScanResponse;
import com.promptguard.service.ScanService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /api/v1/scan}: test the detection engine without calling any AI.
 * Useful for demos ("watch the card number disappear") and for admins tuning detectors.
 *
 * <p>Why POST and not GET? The text goes in the request BODY. GET requests put data in the URL,
 * and URLs end up in server logs, browser history and proxies. Never put sensitive data in a URL.
 */
@RestController
@RequestMapping("/api/v1/scan")
public class ScanController {

    private final ScanService scanService;

    public ScanController(ScanService scanService) {
        this.scanService = scanService;
    }

    /** Returns 200 OK with the masked text and what was found. */
    @PostMapping
    public ScanResponse scan(@Valid @RequestBody ScanRequest request) {
        return scanService.scan(request.text());
    }
}
