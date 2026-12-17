package com.factory.central.access.biometric.support;

import com.factory.central.access.biometric.face.FaceMatchClient;
import com.factory.central.access.biometric.storage.BiometricObjectStorage;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration
public class FaceBiometricTestBeans {

    public static final RecordingFaceMatchClient RECORDING_FACE_CLIENT = new RecordingFaceMatchClient();
    public static final InMemoryBiometricObjectStorage IN_MEMORY_STORAGE = new InMemoryBiometricObjectStorage();

    @Bean
    @Primary
    FaceMatchClient recordingFaceMatchClient() {
        return RECORDING_FACE_CLIENT;
    }

    @Bean
    @Primary
    BiometricObjectStorage inMemoryBiometricObjectStorage() {
        return IN_MEMORY_STORAGE;
    }
}