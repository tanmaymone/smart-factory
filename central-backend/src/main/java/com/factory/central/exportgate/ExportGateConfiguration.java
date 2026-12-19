package com.factory.central.exportgate;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({ExportGateProperties.class, HistoryGateProperties.class})
public class ExportGateConfiguration {}