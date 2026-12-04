package com.factory.central.batchai;

import com.github.f4b6a3.uuid.UuidCreator;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class BatchAiIdGenerator {

    public UUID newId() {
        return UuidCreator.getTimeOrderedEpoch();
    }
}