package com.factory.central.ingestion;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

final class TransactionLocalGuc {

    private static final int MAX_STATEMENT_TIMEOUT_MS = 120_000;

    private TransactionLocalGuc() {}

    static void setStatementTimeoutMs(JdbcTemplate jdbc, int timeoutMs) {
        requireTransaction();
        if (timeoutMs <= 0 || timeoutMs > MAX_STATEMENT_TIMEOUT_MS) {
            throw new IllegalArgumentException("statement_timeout out of range: " + timeoutMs);
        }
        jdbc.queryForObject(
                "SELECT set_config(?, ?, true)", String.class, "statement_timeout", timeoutMs + "ms");
    }

    private static void requireTransaction() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("set_config requires an active transaction");
        }
    }
}