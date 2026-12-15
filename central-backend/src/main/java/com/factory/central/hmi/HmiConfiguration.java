package com.factory.central.hmi;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(HmiProperties.class)
public class HmiConfiguration {}