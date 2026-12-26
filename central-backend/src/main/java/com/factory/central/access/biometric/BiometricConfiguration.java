package com.factory.central.access.biometric;

import com.factory.central.access.AuthProperties;
import com.factory.central.access.biometric.face.DeepInfraFaceMatchClient;
import com.factory.central.access.biometric.face.FaceMatchClient;
import com.factory.central.access.biometric.face.UnavailableFaceMatchClient;
import com.factory.central.access.biometric.storage.BiometricObjectStorageProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(BiometricObjectStorageProperties.class)
public class BiometricConfiguration {

    @Bean
    FaceMatchClient faceMatchClient(AuthProperties authProperties, ObjectMapper objectMapper) {
        if (authProperties.getFace().getVerifyUrl().isBlank()) {
            return new UnavailableFaceMatchClient();
        }
        return new DeepInfraFaceMatchClient(authProperties, objectMapper);
    }
}