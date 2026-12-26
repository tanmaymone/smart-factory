package com.factory.central.hmi;

import com.github.f4b6a3.uuid.UuidCreator;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class HmiIdGenerator {

    public UUID newId() {
        return UuidCreator.getTimeOrderedEpoch();
    }
}