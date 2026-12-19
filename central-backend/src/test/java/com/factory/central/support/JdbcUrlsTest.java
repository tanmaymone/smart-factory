package com.factory.central.support;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-PERSIST-01")
class JdbcUrlsTest {

    @Test
    void appendsQuestionMarkWhenUrlHasNoQuery() {
        assertThat(JdbcUrls.withRewriteBatchedInserts("jdbc:postgresql://localhost:5432/smart_factory"))
                .isEqualTo("jdbc:postgresql://localhost:5432/smart_factory?reWriteBatchedInserts=true");
    }

    @Test
    void appendsAmpersandWhenUrlAlreadyHasQuery() {
        assertThat(JdbcUrls.withRewriteBatchedInserts("jdbc:postgresql://localhost:5432/db?sslmode=disable"))
                .isEqualTo("jdbc:postgresql://localhost:5432/db?sslmode=disable&reWriteBatchedInserts=true");
    }

    @Test
    void leavesUrlUnchangedWhenRewriteAlreadyPresent() {
        String url = "jdbc:postgresql://localhost/db?reWriteBatchedInserts=false";
        assertThat(JdbcUrls.withRewriteBatchedInserts(url)).isSameAs(url);
    }
}