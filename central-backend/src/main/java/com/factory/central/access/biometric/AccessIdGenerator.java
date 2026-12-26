package com.factory.central.access.biometric;

import com.github.f4b6a3.uuid.UuidCreator;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class AccessIdGenerator {

    public UUID newId() {
        return UuidCreator.getTimeOrderedEpoch();
    }
}