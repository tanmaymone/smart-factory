package com.factory.central.access.biometric.face;

import com.factory.central.access.AccessErrorCode;
import com.factory.central.access.AccessException;
import org.springframework.http.HttpStatus;

public class UnavailableFaceMatchClient implements FaceMatchClient {

    @Override
    public double similarity(byte[] referenceImage, byte[] probeImage, String contentType) {
        throw new AccessException(
                AccessErrorCode.FACE_PROVIDER_UNAVAILABLE,
                "Face verification provider is not configured",
                HttpStatus.SERVICE_UNAVAILABLE);
    }
}