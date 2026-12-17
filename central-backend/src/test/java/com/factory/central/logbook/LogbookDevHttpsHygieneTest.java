package com.factory.central.logbook;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-M58")
class LogbookDevHttpsHygieneTest {

    private static Path repoRoot() {
        Path cwd = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
        if (cwd.getFileName().toString().equals("central-backend")) {
            return cwd.getParent();
        }
        return cwd;
    }

  private static String readUtf8(Path path) throws IOException {
        return Files.readString(path);
    }

    @Test
    void sfM5804DevDomainContractAcrossScriptsComposeAndEnvExample() throws IOException {
        Path root = repoRoot();
        String ps1 = readUtf8(root.resolve("scripts/Generate-DevTls.ps1"));
        String sh = readUtf8(root.resolve("scripts/generate-dev-tls.sh"));
        String devCompose = readUtf8(root.resolve("docker-compose.dev.yml"));
        String cloudCompose = readUtf8(root.resolve("docker-compose.cloud.yml"));
        String envExample = readUtf8(root.resolve(".env.example"));

        assertThat(ps1).doesNotContain("DEV_TLS_DOMAIN");
        assertThat(sh).doesNotContain("DEV_TLS_DOMAIN");
        assertThat(ps1).contains("DEV_DOMAIN");
        assertThat(sh).contains("DEV_DOMAIN");

        assertThat(devCompose).contains("PUBLIC_BASE_URL: ${PUBLIC_BASE_URL:-https://${DEV_DOMAIN:-sf.local}}");
        assertThat(devCompose).contains("LOGBOOK_WEBAUTHN_RP_ID: ${LOGBOOK_WEBAUTHN_RP_ID:-${DEV_DOMAIN:-sf.local}}");
        assertThat(devCompose)
                .contains("LOGBOOK_WEBAUTHN_ALLOWED_ORIGINS: ${LOGBOOK_WEBAUTHN_ALLOWED_ORIGINS:-https://${DEV_DOMAIN:-sf.local}}");
        assertThat(devCompose).contains("CENTRAL_BASE_URL: https://caddy");

        assertThat(cloudCompose).contains("PUBLIC_BASE_URL: ${PUBLIC_BASE_URL:-https://${CADDY_SITE_ADDRESS:-localhost}}");
        assertThat(cloudCompose).contains("LOGBOOK_WEBAUTHN_RP_ID: ${LOGBOOK_WEBAUTHN_RP_ID:-${CADDY_SITE_ADDRESS:-localhost}}");
        assertThat(cloudCompose)
                .contains(
                        "LOGBOOK_WEBAUTHN_ALLOWED_ORIGINS: ${LOGBOOK_WEBAUTHN_ALLOWED_ORIGINS:-https://${CADDY_SITE_ADDRESS:-localhost}}");

        assertThat(envExample).contains("DEV_DOMAIN");
        assertThat(envExample).contains("LOGBOOK_WEBAUTHN_ALLOWED_ORIGINS");

        String applicationYml = readUtf8(root.resolve("central-backend/src/main/resources/application.yml"));
        assertThat(applicationYml).contains("public-base-url: ${PUBLIC_BASE_URL:");

        assertThat(ps1).contains("-days", "365");
        assertThat(ps1).contains("authorityKeyIdentifier = keyid,issuer");
        assertThat(sh).contains("-days 365");
        assertThat(sh).contains("authorityKeyIdentifier = keyid,issuer");
    }

    @Test
    void sfM5804CaddyRoutesAndNoLandMatrixIdsInDocsOrRules() throws IOException {
        Path root = repoRoot();
        String routes = readUtf8(root.resolve("infra/caddy/routes.caddy"));
        String caddyDev = readUtf8(root.resolve("infra/caddy/Caddyfile.dev"));

        assertThat(routes).contains("flush_interval -1");
        assertThat(routes).contains("max_size 12MB");
        assertThat(routes).contains("/actuator*");
        assertThat(routes).doesNotContain(":8081");
        assertThat(caddyDev).contains("routes.caddy");

        Path testingRule = root.resolve(".cursor/rules/testing.mdc");
        assertThat(readUtf8(testingRule)).doesNotContain("LAND-");

        try (Stream<Path> paths = Files.walk(root.resolve("central-backend/src/test"))) {
            long landInBackendTests = paths
                    .filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> !p.getFileName().toString().equals("LogbookDevHttpsHygieneTest.java"))
                    .filter(LogbookDevHttpsHygieneTest::containsLandMatrixId)
                    .count();
            assertThat(landInBackendTests).isZero();
        }
    }

    private static boolean containsLandMatrixId(Path path) {
        try {
            String source = Files.readString(path);
            return source.contains("@Tag(\"LAND-") || source.contains("\"LAND-");
        } catch (IOException ex) {
            return false;
        }
    }
}