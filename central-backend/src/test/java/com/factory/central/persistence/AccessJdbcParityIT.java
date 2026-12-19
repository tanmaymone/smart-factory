package com.factory.central.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.factory.central.access.AuthSessionEntity;
import com.factory.central.access.AuthSessionRepository;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.access.TokenHashing;
import com.factory.central.access.biometric.domain.ActorFaceReference;
import com.factory.central.access.biometric.domain.ActorWebAuthnCredential;
import com.factory.central.access.biometric.domain.BiometricEnrollmentToken;
import com.factory.central.access.biometric.domain.EnrollmentPurpose;
import com.factory.central.access.biometric.persistence.ActorFaceReferenceRepository;
import com.factory.central.access.biometric.persistence.ActorWebAuthnCredentialRepository;
import com.factory.central.access.biometric.persistence.BiometricEnrollmentTokenRepository;
import com.factory.central.support.JdbcUrls;
import com.factory.central.support.TimescaleImages;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = {"app.mqtt.broker-url=tcp://127.0.0.1:1", "app.scheduling.enabled=false"})
@Testcontainers
@Tag("SF-PERSIST-08")
class AccessJdbcParityIT {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
                    TimescaleImages.DOCKER_IMAGE.asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("smart_factory")
            .withUsername("smartfactory")
            .withPassword("smartfactory");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> JdbcUrls.forTestDataSource(postgres.getJdbcUrl()));
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        AuthTestSupport.registerBootstrapAdmin(registry);
    }

    @Autowired
    private AuthSessionRepository authSessionRepository;

    @Autowired
    private ActorWebAuthnCredentialRepository webAuthnCredentialRepository;

    @Autowired
    private BiometricEnrollmentTokenRepository enrollmentTokenRepository;

    @Autowired
    private ActorFaceReferenceRepository faceReferenceRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void sessionActiveAndExpiredLookup() {
        Instant now = Instant.parse("2026-12-19T10:00:00Z");
        String activeHash = TokenHashing.sha256Hex("active-" + UUID.randomUUID());
        String expiredHash = TokenHashing.sha256Hex("expired-" + UUID.randomUUID());
        authSessionRepository.save(new AuthSessionEntity(
                activeHash, AuthTestSupport.ADMIN_ID, now.minusSeconds(60), now.plusSeconds(3600)));
        authSessionRepository.save(new AuthSessionEntity(
                expiredHash, AuthTestSupport.ADMIN_ID, now.minusSeconds(7200), now.minusSeconds(60)));
        assertThat(authSessionRepository.findActiveByTokenHash(activeHash, now)).isPresent();
        assertThat(authSessionRepository.findActiveByTokenHash(expiredHash, now)).isEmpty();
    }

    @Test
    void webAuthnSignCountAdvancesAtomically() {
        UUID id = UUID.randomUUID();
        byte[] userHandle = new byte[16];
        for (int i = 0; i < 16; i++) {
            userHandle[i] = (byte) (i + 1);
        }
        Instant now = Instant.now();
        webAuthnCredentialRepository.save(new ActorWebAuthnCredential(
                id,
                AuthTestSupport.ADMIN_ID,
                userHandle,
                ("cred-" + id).getBytes(),
                new byte[] {1, 2, 3, 4},
                1L,
                "usb",
                "parity-key",
                now));
        int first = webAuthnCredentialRepository.advanceSignCountAtomically(id, 2L, now.plusSeconds(1));
        int stale = webAuthnCredentialRepository.advanceSignCountAtomically(id, 2L, now.plusSeconds(2));
        assertThat(first).isEqualTo(1);
        assertThat(stale).isZero();
        assertThat(webAuthnCredentialRepository.findByActorIdAndId(AuthTestSupport.ADMIN_ID, id))
                .isPresent()
                .get()
                .extracting(ActorWebAuthnCredential::getSignCount)
                .isEqualTo(2L);
    }

    @Test
    void enrollmentTokenPurposeConsume() {
        UUID id = UUID.randomUUID();
        Instant now = Instant.now();
        enrollmentTokenRepository.save(new BiometricEnrollmentToken(
                id,
                AuthTestSupport.ADMIN_ID,
                TokenHashing.sha256Hex("enroll-" + id),
                "ENROLL",
                AuthTestSupport.ADMIN_ID,
                EnrollmentPurpose.WEBAUTHN.name(),
                now,
                now.plusSeconds(600)));
        int wrongPurpose =
                enrollmentTokenRepository.consumeTokenCas(id, now.plusSeconds(1), EnrollmentPurpose.FACE.name());
        int matching =
                enrollmentTokenRepository.consumeTokenCas(id, now.plusSeconds(2), EnrollmentPurpose.WEBAUTHN.name());
        int replay =
                enrollmentTokenRepository.consumeTokenCas(id, now.plusSeconds(3), EnrollmentPurpose.WEBAUTHN.name());
        assertThat(wrongPurpose).isZero();
        assertThat(matching).isEqualTo(1);
        assertThat(replay).isZero();
        assertThat(enrollmentTokenRepository.findById(id))
                .isPresent()
                .get()
                .extracting(BiometricEnrollmentToken::getConsumedAt)
                .isNotNull();
    }

    @Test
    void faceUpsertIsAtomic() {
        Instant now = Instant.now();
        faceReferenceRepository.save(new ActorFaceReference(
                AuthTestSupport.ADMIN_ID, "faces/first.jpg", "image/jpeg", "a".repeat(64), AuthTestSupport.ADMIN_ID, now));
        faceReferenceRepository.save(new ActorFaceReference(
                AuthTestSupport.ADMIN_ID,
                "faces/second.jpg",
                "image/jpeg",
                "b".repeat(64),
                AuthTestSupport.ADMIN_ID,
                now.plusSeconds(5)));
        Integer rows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM actor_face_reference WHERE actor_id = ?",
                Integer.class,
                AuthTestSupport.ADMIN_ID);
        assertThat(rows).isEqualTo(1);
        assertThat(faceReferenceRepository.findById(AuthTestSupport.ADMIN_ID))
                .isPresent()
                .get()
                .extracting(ActorFaceReference::getObjectKey)
                .isEqualTo("faces/second.jpg");
    }
}
