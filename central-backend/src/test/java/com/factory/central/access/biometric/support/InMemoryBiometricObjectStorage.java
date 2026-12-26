package com.factory.central.access.biometric.support;

import com.factory.central.access.AccessErrorCode;
import com.factory.central.access.AccessException;
import com.factory.central.access.biometric.storage.BiometricObjectStorage;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

public class InMemoryBiometricObjectStorage implements BiometricObjectStorage {

    /** When set, {@link #getObjectBytes(String)} asserts pool active count matches (integration harness). */
    public static volatile int expectedHikariActiveCount = -1;
    public static volatile java.util.function.IntSupplier hikariActiveConnections;

    private final Map<String, byte[]> objects = new ConcurrentHashMap<>();

    public void resetHarness() {
        expectedHikariActiveCount = -1;
        hikariActiveConnections = null;
    }

    public void reset() {
        objects.clear();
        resetHarness();
    }

    public boolean contains(String key) {
        return objects.containsKey(key);
    }

    @Override
    public void putObject(String key, byte[] content, String contentType) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("BiometricObjectStorage.put must run outside a transaction");
        }
        assertHikariBaseline();
        objects.put(key, content);
    }

    @Override
    public byte[] getObjectBytes(String key) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("BiometricObjectStorage.get must run outside a transaction");
        }
        byte[] bytes = objects.get(key);
        if (bytes == null) {
            throw new AccessException(
                    AccessErrorCode.FACE_REFERENCE_MISSING,
                    "Face reference object not found",
                    HttpStatus.FORBIDDEN);
        }
        assertHikariBaseline();
        return bytes;
    }

    @Override
    public void deleteObject(String key) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("BiometricObjectStorage.delete must run outside a transaction");
        }
        assertHikariBaseline();
        objects.remove(key);
    }

    static void assertHikariBaseline() {
        if (expectedHikariActiveCount < 0 || hikariActiveConnections == null) {
            return;
        }
        int active = hikariActiveConnections.getAsInt();
        if (active != expectedHikariActiveCount) {
            throw new IllegalStateException(
                    "Expected Hikari active connections " + expectedHikariActiveCount + " but was " + active);
        }
    }
}