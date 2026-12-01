package com.factory.central.logbook;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(LogbookProperties.class)
public class LogbookConfiguration {}