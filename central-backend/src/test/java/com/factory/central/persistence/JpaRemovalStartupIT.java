package com.factory.central.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.factory.central.CentralBackendApplication;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.support.JdbcUrls;
import com.factory.central.support.TimescaleImages;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

@SpringBootTest
@Testcontainers
@Tag("SF-PERSIST-08")
class JpaRemovalStartupIT {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
                    TimescaleImages.DOCKER_IMAGE.asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("smart_factory")
            .withUsername("smartfactory")
            .withPassword("smartfactory");

    @Container
    static GenericContainer<?> mosquitto = new GenericContainer<>(DockerImageName.parse("eclipse-mosquitto:2"))
            .withExposedPorts(1883)
            .withCopyFileToContainer(
                    MountableFile.forClasspathResource("mosquitto-test.conf"),
                    "/mosquitto/config/mosquitto.conf");

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> JdbcUrls.forTestDataSource(postgres.getJdbcUrl()));
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add(
                "app.mqtt.broker-url",
                () -> "tcp://" + mosquitto.getHost() + ":" + mosquitto.getMappedPort(1883));
        AuthTestSupport.registerBootstrapAdmin(registry);
    }

    @Autowired
    private ApplicationContext context;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private DataSource dataSource;

    @Test
    void hibernateClassesAreAbsent() {
        assertThatThrownBy(() -> Class.forName("org.hibernate.Session"))
                .isInstanceOf(ClassNotFoundException.class);
    }

    @Test
    void transactionManagerIsDataSourceAndJpaBeansAreAbsent() {
        assertThat(transactionManager).isInstanceOf(DataSourceTransactionManager.class);
        assertThat(context.getBeanNamesForType(PlatformTransactionManager.class)).isNotEmpty();
        Map<String, ?> beans = context.getBeansOfType(Object.class);
        assertThat(beans.keySet())
                .noneMatch(name -> name.toLowerCase().contains("entitymanager")
                        || name.toLowerCase().contains("jpa"));
        assertThat(context.getBeanNamesForType(DataSource.class)).isNotEmpty();
    }

    @Test
    void flywayValidatesThroughV27AndModulithBoundariesHold() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        Integer versions = jdbc.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = true AND version IS NOT NULL",
                Integer.class);
        String latest = jdbc.queryForObject(
                "SELECT version FROM flyway_schema_history WHERE success = true AND version IS NOT NULL ORDER BY installed_rank DESC LIMIT 1",
                String.class);
        assertThat(versions).isEqualTo(27);
        assertThat(latest).isEqualTo("27");
        ApplicationModules.of(CentralBackendApplication.class).verify();
    }
}
