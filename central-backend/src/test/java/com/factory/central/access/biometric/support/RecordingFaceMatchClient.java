package com.factory.central.access.biometric.support;

import com.factory.central.access.AccessErrorCode;
import com.factory.central.access.AccessException;
import com.factory.central.access.biometric.face.FaceMatchClient;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

public class RecordingFaceMatchClient implements FaceMatchClient {

    public enum Mode {
        MATCH,
        BELOW_THRESHOLD,
        TIMEOUT
    }

    private volatile Mode mode = Mode.MATCH;
    private volatile Runnable onSimilarity;

    private final AtomicBoolean similarityInvokedOutsideTx = new AtomicBoolean(false);

    public void reset() {
        mode = Mode.MATCH;
        onSimilarity = null;
        similarityInvokedOutsideTx.set(false);
    }

    public void setMode(Mode mode) {
        this.mode = mode;
    }

    public void setOnSimilarity(Runnable onSimilarity) {
        this.onSimilarity = onSimilarity;
    }

    public boolean similarityInvokedOutsideTransaction() {
        return similarityInvokedOutsideTx.get();
    }

    @Override
    public double similarity(byte[] referenceImage, byte[] probeImage, String contentType) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("FaceMatchClient.similarity must run outside a transaction");
        }
        InMemoryBiometricObjectStorage.assertHikariBaseline();
        similarityInvokedOutsideTx.set(true);
        if (mode == Mode.TIMEOUT) {
            throw new AccessException(
                    AccessErrorCode.FACE_PROVIDER_TIMEOUT,
                    "Face verification provider timed out",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }
        if (onSimilarity != null) {
            onSimilarity.run();
        }
        return mode == Mode.BELOW_THRESHOLD ? 0.1 : 0.95;
    }
}