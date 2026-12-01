package com.factory.central.logbook.service;

import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
public class LogbookEvidenceSeam {

    public String storeIfPresent(MultipartFile evidence) {
        if (evidence == null || evidence.isEmpty()) {
            return null;
        }
        return null;
    }
}