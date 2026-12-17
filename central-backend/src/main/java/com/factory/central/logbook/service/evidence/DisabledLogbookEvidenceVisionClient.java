package com.factory.central.logbook.service.evidence;

import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Placeholder when vision review is disabled so tests can {@code @MockitoBean} the interface
 * without colliding with a second production client bean.
 */
@Component
@ConditionalOnProperty(name = "app.logbook.evidence-review.enabled", havingValue = "false", matchIfMissing = true)
public class DisabledLogbookEvidenceVisionClient implements LogbookEvidenceVisionClient {

    @Override
    public List<VisionReadingVerdict> reviewPhoto(String objectKey, List<VisionReadingContext> readings) {
        throw new IllegalStateException("Evidence review vision client must not run when review is disabled");
    }
}