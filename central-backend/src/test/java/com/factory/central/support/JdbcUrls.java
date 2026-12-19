package com.factory.central.support;

/** Test datasource URL helpers; Commit 3 flips {@link #forTestDataSource} to enable batch rewrite. */
public final class JdbcUrls {

    private JdbcUrls() {}

    public static String forTestDataSource(String url) {
        return withRewriteBatchedInserts(url);
    }

    public static String withRewriteBatchedInserts(String url) {
        if (url == null || url.isBlank()) {
            return url;
        }
        if (url.contains("reWriteBatchedInserts=")) {
            return url;
        }
        return url.contains("?") ? url + "&reWriteBatchedInserts=true" : url + "?reWriteBatchedInserts=true";
    }
}