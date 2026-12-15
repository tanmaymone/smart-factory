package com.factory.central.hmi.storage;

import org.springframework.transaction.support.TransactionSynchronizationManager;

public final class AssertingHmiObjectStorage implements HmiObjectStorage {

    private final HmiObjectStorage delegate;

    public AssertingHmiObjectStorage(HmiObjectStorage delegate) {
        this.delegate = delegate;
    }

    @Override
    public void putObject(String key, byte[] content, String contentType) {
        assertNoTransaction("putObject");
        delegate.putObject(key, content, contentType);
    }

    @Override
    public StoredObject openObject(String key) {
        assertNoTransaction("openObject");
        return delegate.openObject(key);
    }

    @Override
    public void deleteQuietly(String key) {
        assertNoTransaction("deleteObject");
        delegate.deleteQuietly(key);
    }

    private static void assertNoTransaction(String operation) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new AssertionError(operation + " must not run inside a transaction");
        }
    }
}