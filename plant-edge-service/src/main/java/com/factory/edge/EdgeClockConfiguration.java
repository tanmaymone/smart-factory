package com.factory.edge;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EdgeClockConfiguration {

    @Bean
    Clock utcClock() {
        return Clock.systemUTC();
    }
}