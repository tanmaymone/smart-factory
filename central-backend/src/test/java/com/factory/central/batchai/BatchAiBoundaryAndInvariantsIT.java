package com.factory.central.batchai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.factory.central.CentralBackendApplication;
import com.factory.central.batchai.scheduler.BatchPhaseSummaryIncrementalScheduler;
import com.factory.central.command.CommandService;
import com.factory.central.command.CommandController;
import com.factory.central.ingestion.TelemetryHistoryRepository;
import com.factory.central.recipe.RecipeM61TestSupport;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = {"app.scheduling.enabled=false", "app.mqtt.broker-url=tcp://127.0.0.1:1"})
@Testcontainers
@Tag("SF-M64")
@Tag("SF-M64-04")
class BatchAiBoundaryAndInvariantsIT extends RecipeM61TestSupport {

    @Container static final PostgreSQLContainer<?> postgres = POSTGRES;
    @Container static final GenericContainer<?> mosquitto = MOSQUITTO;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerBaseProperties(registry);
    }

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void modulithBoundariesVerify() {
        ApplicationModules.of(CentralBackendApplication.class).verify();
    }

    @Test
    void archUnitBatchAiDoesNotDependOnCommandOrIngestionWritePaths() {
        JavaClasses classes = new ClassFileImporter().importPackages("com.factory.central");
        ArchRuleDefinition.noClasses()
                .that()
                .resideInAPackage("com.factory.central.batchai..")
                .should()
                .accessClassesThat()
                .belongToAnyOf(CommandService.class, CommandController.class, TelemetryHistoryRepository.class)
                .check(classes);
        ArchRuleDefinition.noClasses()
                .that()
                .resideInAPackage("com.factory.central.batchai..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage("com.factory.central.mqtt..")
                .check(classes);
    }

    @Test
    void archUnitRecipeDoesNotDependOnBatchAi() {
        JavaClasses classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.factory.central.recipe");
        ArchRuleDefinition.noClasses()
                .that()
                .resideInAPackage("com.factory.central.recipe..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage("com.factory.central.batchai..")
                .check(classes);
    }

    @Test
    void schedulingDisabledOmitsIncrementalSchedulerBean() {
        assertThat(applicationContext.getBeansOfType(BatchPhaseSummaryIncrementalScheduler.class))
                .isEmpty();
    }

    @Test
    void commandAuditOriginTypeStillImmutable() {
        jdbcTemplate.update(
                """
                INSERT INTO command_audit_logs (
                    command_id, site_id, line_id, tag_code, requested_value, requested_by,
                    reason, status, origin_type, created_at
                ) VALUES (
                    gen_random_uuid(), 'INDORE', 'LINE-01', 'VALVE_101_POS',
                    '50', 'boundary-m64@factory.com', 'm64 boundary', 'ACKED', 'OPERATOR', NOW()
                )
                """);
        assertThatThrownBy(() ->
                        jdbcTemplate.update(
                                "UPDATE command_audit_logs SET origin_type = 'AI_ASSISTED' WHERE requested_by = 'boundary-m64@factory.com'"))
                .hasMessageContaining("immutable");
    }

    @Test
    void logbookReadingValueStillImmutable() {
        jdbcTemplate
                .query(
                        "SELECT id FROM logbook_reading ORDER BY recorded_at DESC LIMIT 1",
                        (rs, row) -> rs.getObject("id", java.util.UUID.class))
                .stream()
                .findFirst()
                .ifPresent(id -> assertThatThrownBy(() -> jdbcTemplate.update(
                                "UPDATE logbook_reading SET value_text = 'tampered' WHERE id = ?", id))
                        .hasMessageContaining("logbook_reading rows are immutable"));
    }
}