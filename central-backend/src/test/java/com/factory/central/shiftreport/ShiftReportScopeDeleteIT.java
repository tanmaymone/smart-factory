package com.factory.central.shiftreport;

import static org.assertj.core.api.Assertions.assertThat;

import com.factory.central.access.ActorContext;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.registry.Line;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryDeletePreviewResponse;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.RegistryScopeDeleteService;
import com.factory.central.registry.Site;
import com.factory.central.registry.SiteRepository;
import com.factory.central.registry.SiteStatus;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = {"app.scheduling.enabled=false"})
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-SR")
@Tag("SF-SR-04")
class ShiftReportScopeDeleteIT extends ShiftReportTestSupport {

    private static final String LINE = "L1";

    private String lineSite;

    @Container
    static final PostgreSQLContainer<?> postgres = POSTGRES;

    @Container
    static final GenericContainer<?> mosquitto = MOSQUITTO;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerBase(registry);
    }

    @Autowired
    private SiteRepository siteRepository;

    @Autowired
    private LineRepository lineRepository;

    @Autowired
    private RegistryScopeDeleteService scopeDeleteService;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID scheduleId;
    private UUID runId;
    private UUID deliveryId;

    @BeforeEach
    void seedDraftScopeWithShiftArtifacts() {
        lineSite = "SR-DEL-" + UUID.randomUUID().toString().substring(0, 8);
        siteRepository.save(
                new Site(lineSite, "Shift delete", "UTC", SiteStatus.ONLINE, RegistryLifecycle.DRAFT, null, null));
        lineRepository.save(new Line(lineSite, LINE, "Line 1", RegistryLifecycle.DRAFT));
        Instant now = Instant.now();
        scheduleId = UUID.randomUUID();
        runId = UUID.randomUUID();
        deliveryId = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO shift_report_schedule
                  (id, site_id, line_id, name, local_start, local_end, weekday_mask, enabled,
                   owner_actor_id, created_at, updated_at)
                VALUES (?, ?, ?, 'Night', '06:00', '14:00', 127, true, ?, ?, ?)
                """,
                scheduleId,
                lineSite,
                LINE,
                AuthTestSupport.ADMIN_ID,
                Timestamp.from(now),
                Timestamp.from(now));
        jdbc.update(
                """
                INSERT INTO shift_report_recipient (id, schedule_id, email, enabled, created_at)
                VALUES (?, ?, 'scope-del@test.local', true, ?)
                """,
                UUID.randomUUID(),
                scheduleId,
                Timestamp.from(now));
        Instant windowStart = now.minusSeconds(3600 * 8);
        Instant windowEnd = now.minusSeconds(3600);
        jdbc.update(
                """
                INSERT INTO shift_report_run
                  (id, schedule_id, site_id, line_id, shift_window_start, shift_window_end,
                   status, claim_epoch, ai_status, claim_expires_at, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, 'SENT', 1, 'SKIPPED', ?, ?, ?)
                """,
                runId,
                scheduleId,
                lineSite,
                LINE,
                Timestamp.from(windowStart),
                Timestamp.from(windowEnd),
                Timestamp.from(now.plusSeconds(60)),
                Timestamp.from(now),
                Timestamp.from(now));
        jdbc.update(
                """
                INSERT INTO shift_report_delivery
                  (id, run_id, attempt_no, recipient_email, outcome, attempted_at)
                VALUES (?, ?, 1, 'scope-del@test.local', 'SENT', ?)
                """,
                deliveryId,
                runId,
                Timestamp.from(now));
    }

    @Test
    void draftLineDeletePreviewsScheduleCountAndRetainsDeliveryRows() {
        RegistryDeletePreviewResponse preview = scopeDeleteService.previewLine(lineSite, LINE, false);
        assertThat(preview.shiftReportScheduleCount()).isEqualTo(1L);
        assertThat(preview.blockers()).isEmpty();

        scopeDeleteService.deleteLine(
                new ActorContext(AuthTestSupport.ADMIN_ID, "Admin", ActorRole.ONBOARDING_ADMIN), lineSite, LINE);

        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM shift_report_schedule WHERE site_id = ? AND line_id = ?",
                        Long.class,
                        lineSite,
                        LINE))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM shift_report_recipient WHERE schedule_id = ?",
                        Long.class,
                        scheduleId))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM shift_report_delivery WHERE id = ?", Long.class, deliveryId))
                .isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM shift_report_run WHERE id = ?", Long.class, runId))
                .isEqualTo(1L);
    }

    @Test
    void draftSiteDeletePreviewsSiteWideScheduleCountAndRetainsDeliveryRows() {
        final String siteCode = "SR-SITE-" + UUID.randomUUID().toString().substring(0, 8);
        siteRepository.save(
                new Site(siteCode, "Shift site delete", "UTC", SiteStatus.ONLINE, RegistryLifecycle.DRAFT, null, null));
        lineRepository.save(new Line(siteCode, "L1", "Line 1", RegistryLifecycle.DRAFT));
        lineRepository.save(new Line(siteCode, "L2", "Line 2", RegistryLifecycle.DRAFT));
        Instant now = Instant.now();
        UUID scheduleL1 = UUID.randomUUID();
        UUID scheduleL2 = UUID.randomUUID();
        UUID siteRunId = UUID.randomUUID();
        UUID siteDeliveryId = UUID.randomUUID();
        insertSchedule(scheduleL1, siteCode, "L1", now);
        insertSchedule(scheduleL2, siteCode, "L2", now);
        jdbc.update(
                """
                INSERT INTO shift_report_run
                  (id, schedule_id, site_id, line_id, shift_window_start, shift_window_end,
                   status, claim_epoch, ai_status, claim_expires_at, created_at, updated_at)
                VALUES (?, ?, ?, 'L1', ?, ?, 'SENT', 1, 'SKIPPED', ?, ?, ?)
                """,
                siteRunId,
                scheduleL1,
                siteCode,
                Timestamp.from(now.minusSeconds(7200)),
                Timestamp.from(now.minusSeconds(3600)),
                Timestamp.from(now.plusSeconds(60)),
                Timestamp.from(now),
                Timestamp.from(now));
        jdbc.update(
                """
                INSERT INTO shift_report_delivery
                  (id, run_id, attempt_no, recipient_email, outcome, attempted_at)
                VALUES (?, ?, 1, 'site-del@test.local', 'SENT', ?)
                """,
                siteDeliveryId,
                siteRunId,
                Timestamp.from(now));

        RegistryDeletePreviewResponse preview = scopeDeleteService.previewSite(siteCode, false);
        assertThat(preview.shiftReportScheduleCount()).isEqualTo(2L);
        assertThat(preview.blockers()).isEmpty();

        scopeDeleteService.deleteSite(
                new ActorContext(AuthTestSupport.ADMIN_ID, "Admin", ActorRole.ONBOARDING_ADMIN), siteCode);

        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM shift_report_schedule WHERE site_id = ?", Long.class, siteCode))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM shift_report_delivery WHERE id = ?", Long.class, siteDeliveryId))
                .isEqualTo(1L);
        assertThat(siteRepository.findById(siteCode)).isEmpty();
    }

    private void insertSchedule(UUID scheduleId, String siteId, String lineId, Instant now) {
        jdbc.update(
                """
                INSERT INTO shift_report_schedule
                  (id, site_id, line_id, name, local_start, local_end, weekday_mask, enabled,
                   owner_actor_id, created_at, updated_at)
                VALUES (?, ?, ?, 'Night', '06:00', '14:00', 127, true, ?, ?, ?)
                """,
                scheduleId,
                siteId,
                lineId,
                AuthTestSupport.ADMIN_ID,
                Timestamp.from(now),
                Timestamp.from(now));
    }
}