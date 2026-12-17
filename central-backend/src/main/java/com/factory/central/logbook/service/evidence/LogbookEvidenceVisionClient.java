package com.factory.central.logbook.service.evidence;

import java.util.List;
import java.util.UUID;

public interface LogbookEvidenceVisionClient {

    List<VisionReadingVerdict> reviewPhoto(String objectKey, List<VisionReadingContext> readings);

    record VisionReadingContext(UUID readingId, String parameterName, String unit, String valueText) {}

    record VisionReadingVerdict(UUID readingId, String verdict, String issues) {}
}