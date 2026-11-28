package com.promptguard.service;

import com.promptguard.detection.Detection;
import com.promptguard.detection.DetectionService;
import com.promptguard.detection.MaskedSpan;
import com.promptguard.detection.MaskingResult;
import com.promptguard.detection.MaskingService;
import com.promptguard.dto.ScanResponse;
import com.promptguard.entity.DetectorType;
import org.springframework.stereotype.Service;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Connects the detection engine to the API: detect → mask → build response.
 *
 * <p>Why a separate service instead of doing this in the controller? The controller should
 * only deal with HTTP. In Phase 3 the gateway will reuse DetectionService and MaskingService
 * the same way, and keeping the steps here makes that reuse obvious.
 *
 * <p>No {@code @Transactional}: this flow never touches the database.
 */
@Service
public class ScanService {

    private final DetectionService detectionService;
    private final MaskingService maskingService;

    public ScanService(DetectionService detectionService, MaskingService maskingService) {
        this.detectionService = detectionService;
        this.maskingService = maskingService;
    }

    public ScanResponse scan(String text) {
        List<Detection> detections = detectionService.detect(text);          // 1. find
        MaskingResult result = maskingService.mask(text, detections);        // 2. mask

        // 3. Count per type with the Streams API:
        //    groupingBy(type) puts spans into buckets by type, counting() counts each bucket.
        //    The EnumMap::new argument says "use an EnumMap", so JSON keys come out in enum order.
        Map<DetectorType, Long> countsByType = result.spans().stream()
                .collect(Collectors.groupingBy(
                        MaskedSpan::type,
                        () -> new EnumMap<>(DetectorType.class),
                        Collectors.counting()));

        // Note: result.tokenToValue() (the secret map) is intentionally NOT put in the response.
        return new ScanResponse(result.maskedText(), result.spans().size(), countsByType, result.spans());
    }
}
