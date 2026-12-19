package com.factory.central.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Landmine 1 baseline: production {@code batchUpdate} sites must stay plain INSERT without
 * {@code ON CONFLICT} / {@code RETURNING} / generated keys before rewrite is enabled.
 */
@Tag("SF-PERSIST-01")
class BatchWriteInventoryTest {

    private static final List<BatchSite> DOCUMENTED =
            List.of(
                    new BatchSite(
                            "com.factory.central.ingestion.TelemetryHistoryRepository",
                            "batchInsert",
                            false,
                            false),
                    new BatchSite(
                            "com.factory.central.recipe.signal.BatchSignalMetricsJdbcRepository",
                            "batchInsert",
                            false,
                            false));

    @Test
    void assertsDocumentedBatchSitesMatchClasspathScan() throws IOException {
        Path mainRoot = Path.of("src/main/java");
        List<BatchSite> scanned = scanBatchSites(mainRoot);
        assertThat(scanned)
                .as("unexpected new production batchUpdate sites — update inventory before enabling rewrite")
                .containsExactlyInAnyOrderElementsOf(DOCUMENTED);
    }

    private static List<BatchSite> scanBatchSites(Path mainRoot) throws IOException {
        Pattern batchUpdate = Pattern.compile("\\.batchUpdate\\s*\\(");
        Pattern onConflict = Pattern.compile("ON\\s+CONFLICT", Pattern.CASE_INSENSITIVE);
        Pattern returning = Pattern.compile("\\bRETURNING\\b", Pattern.CASE_INSENSITIVE);
        List<BatchSite> sites = new ArrayList<>();
        try (Stream<Path> paths = Files.walk(mainRoot)) {
            paths.filter(p -> p.toString().endsWith(".java")).forEach(path -> scanFile(path, batchUpdate, onConflict, returning, sites));
        }
        return sites;
    }

    private static void scanFile(
            Path path,
            Pattern batchUpdate,
            Pattern onConflict,
            Pattern returning,
            List<BatchSite> sites) {
        String text;
        try {
            text = Files.readString(path);
        } catch (IOException ex) {
            return;
        }
        if (!batchUpdate.matcher(text).find()) {
            return;
        }
        String fqcn = toFqcn(path);
        boolean conflict = onConflict.matcher(text).find();
        boolean ret = returning.matcher(text).find();
        String method = text.contains("void batchInsert") ? "batchInsert" : "batchUpdate";
        sites.add(new BatchSite(fqcn, method, conflict, ret));
    }

    private static String toFqcn(Path path) {
        String rel = path.toString().replace('\\', '/');
        int idx = rel.indexOf("src/main/java/");
        String pkgPath = rel.substring(idx + "src/main/java/".length()).replace(".java", "");
        return pkgPath.replace('/', '.');
    }

    private record BatchSite(String className, String method, boolean onConflict, boolean returning) {}
}