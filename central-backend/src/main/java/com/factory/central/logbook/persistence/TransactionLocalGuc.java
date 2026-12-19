package com.factory.central.logbook.persistence;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

final class TransactionLocalGuc {

    private TransactionLocalGuc() {}

    static void setLocalFlag(NamedParameterJdbcTemplate jdbc, String name, String value) {
        requireTransaction();
        jdbc.getJdbcTemplate().queryForObject("SELECT set_config(?, ?, true)", String.class, name, value);
    }

    private static void requireTransaction() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("set_config requires an active transaction");
        }
    }
}