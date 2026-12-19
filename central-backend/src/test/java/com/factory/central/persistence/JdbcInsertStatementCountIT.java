package com.factory.central.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.factory.central.access.AuthBootstrapRunner;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.command.CommandAuditJdbcRepository;
import com.factory.central.command.CommandAuditLog;
import com.factory.central.command.CommandStatus;
import com.factory.central.logbook.domain.LogbookEquipment;
import com.factory.central.logbook.domain.LogbookParameter;
import com.factory.central.logbook.persistence.LogbookCorrectionJdbcRepository;
import com.factory.central.logbook.persistence.LogbookEquipmentRepository;
import com.factory.central.logbook.persistence.LogbookParameterRepository;
import com.factory.central.logbook.persistence.LogbookReadingJdbcRepository;
import com.factory.central.registry.Protocol;
import com.factory.central.registry.Site;
import com.factory.central.registry.SiteConfigRevisionService;
import com.factory.central.registry.SiteRepository;
import com.factory.central.registry.SiteStatus;
import com.factory.central.registry.TagDataType;
import com.factory.central.registry.TagMapping;
import com.factory.central.registry.TagMappingRepository;
import com.factory.central.support.JdbcUrls;
import com.factory.central.support.TimescaleImages;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import org.springframework.jdbc.datasource.DelegatingDataSource;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = {"app.mqtt.broker-url=tcp://127.0.0.1:1", "app.scheduling.enabled=false"})
@Testcontainers
@Tag("SF-PERSIST-03")
class JdbcInsertStatementCountIT {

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
    private DataSource dataSource;

    @Autowired
    private CommandAuditJdbcRepository commandAuditJdbcRepository;

    @Autowired
    private LogbookReadingJdbcRepository readingJdbcRepository;

    @Autowired
    private LogbookCorrectionJdbcRepository correctionJdbcRepository;

    @Autowired
    private LogbookEquipmentRepository equipmentRepository;

    @Autowired
    private LogbookParameterRepository parameterRepository;

    @Autowired
    private SiteRepository siteRepository;

    @Autowired
    private SiteConfigRevisionService revisionService;

    @Autowired
    private TagMappingRepository tagMappingRepository;

    @Autowired
    private AuthBootstrapRunner bootstrapRunner;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private CountingDataSource counting;

    @BeforeEach
    void bindCounting() {
        assertThat(dataSource).isInstanceOf(CountingDataSource.class);
        counting = (CountingDataSource) dataSource;
        counting.reset();
    }

    @Test
    void commandAuditInsert() {
        UUID commandId = UUID.randomUUID();
        commandAuditJdbcRepository.insert(new CommandAuditLog(
                commandId,
                "INDORE",
                "LINE-01",
                "VALVE_101_POS",
                "55",
                "2",
                "operator@factory.com",
                "count insert",
                CommandStatus.VALIDATED_DISPATCHED,
                null,
                Instant.now()));
        assertThat(counting.inserts()).isGreaterThanOrEqualTo(1);
        assertThat(counting.selects()).isZero();
    }

    @Test
    void logbookReadingInsert() {
        UUID equipmentId = UUID.randomUUID();
        UUID parameterId = UUID.randomUUID();
        Instant now = Instant.now();
        equipmentRepository.insert(new LogbookEquipment(
                equipmentId, "INDORE", "LINE-01", null, "CNT-EQ-" + equipmentId, UUID.randomUUID(), now));
        parameterRepository.insert(new LogbookParameter(parameterId, equipmentId, "P1", "C", 0d, 100d, now));
        counting.reset();
        boolean inserted = readingJdbcRepository.insertReading(
                UUID.randomUUID(),
                "INDORE",
                "LINE-01",
                equipmentId,
                parameterId,
                null,
                null,
                "12.5",
                12.5d,
                AuthTestSupport.ADMIN_ID,
                now,
                null,
                null,
                "idem-" + UUID.randomUUID());
        assertThat(inserted).isTrue();
        assertThat(counting.inserts()).isGreaterThanOrEqualTo(1);
        assertThat(counting.selects()).isZero();
    }

    @Test
    void logbookCorrectionInsert() {
        UUID equipmentId = UUID.randomUUID();
        UUID parameterId = UUID.randomUUID();
        UUID readingId = UUID.randomUUID();
        Instant now = Instant.now();
        equipmentRepository.insert(new LogbookEquipment(
                equipmentId, "INDORE", "LINE-01", null, "CNT-CORR-" + equipmentId, UUID.randomUUID(), now));
        parameterRepository.insert(new LogbookParameter(parameterId, equipmentId, "P1", "C", 0d, 100d, now));
        readingJdbcRepository.insertReading(
                readingId,
                "INDORE",
                "LINE-01",
                equipmentId,
                parameterId,
                null,
                null,
                "10",
                10d,
                AuthTestSupport.ADMIN_ID,
                now,
                null,
                null,
                "idem-corr-" + readingId);
        counting.reset();
        int rows = correctionJdbcRepository.insertRequest(
                UUID.randomUUID(),
                readingId,
                "INDORE",
                "LINE-01",
                "UPDATE",
                "11",
                11d,
                "count correction insert",
                AuthTestSupport.ADMIN_ID,
                now);
        assertThat(rows).isEqualTo(1);
        assertThat(counting.inserts()).isGreaterThanOrEqualTo(1);
        assertThat(counting.selects()).isZero();
    }

    @Test
    void siteInsertThenRevisionSeed() {
        String siteId = "CNT" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        counting.reset();
        siteRepository.insert(new Site(siteId, "Count Plant", "Asia/Kolkata", SiteStatus.ONLINE));
        revisionService.seedIfAbsent(siteId);
        assertThat(counting.inserts()).isGreaterThanOrEqualTo(2);
        assertThat(counting.selects()).isZero();
    }

    @Test
    void tagInsertThenRevisionBump() {
        String tagCode = "CNT_TAG_" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        counting.reset();
        tagMappingRepository.insert(new TagMapping(
                UUID.randomUUID(),
                "INDORE",
                "LINE-01",
                tagCode,
                "count tag",
                Protocol.OPC_UA,
                "opc.tcp://localhost:53530/OPCUA/SimulationServer",
                "ns=3;s=" + tagCode,
                TagDataType.FLOAT,
                "C",
                false,
                null,
                null,
                0.2,
                null,
                null,
                null,
                null,
                null));
        revisionService.bump("INDORE");
        assertThat(counting.inserts()).isGreaterThanOrEqualTo(2);
        assertThat(counting.selects()).isZero();
    }

    @Test
    void actorsBootstrapJdbcUpdate() {
        jdbcTemplate.update("UPDATE actors SET bootstrap = false");
        counting.reset();
        bootstrapRunner.run();
        assertThat(counting.updates()).isGreaterThanOrEqualTo(1);
        Boolean bootstrap = jdbcTemplate.queryForObject(
                "SELECT bootstrap FROM actors WHERE actor_id = ?", Boolean.class, AuthTestSupport.ADMIN_ID);
        assertThat(bootstrap).isTrue();
    }

    @TestConfiguration
    static class CountingConfig {
        @Bean
        static BeanPostProcessor countingDataSourcePostProcessor() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String beanName) {
                    if ("dataSource".equals(beanName)
                            && bean instanceof DataSource ds
                            && !(bean instanceof CountingDataSource)) {
                        return new CountingDataSource(ds);
                    }
                    return bean;
                }
            };
        }
    }

    static final class CountingDataSource extends DelegatingDataSource {
        private final AtomicInteger inserts = new AtomicInteger();
        private final AtomicInteger selects = new AtomicInteger();
        private final AtomicInteger updates = new AtomicInteger();

        CountingDataSource(DataSource delegate) {
            super(delegate);
        }

        void reset() {
            inserts.set(0);
            selects.set(0);
            updates.set(0);
        }

        int inserts() {
            return inserts.get();
        }

        int selects() {
            return selects.get();
        }

        int updates() {
            return updates.get();
        }

        @Override
        public Connection getConnection() throws SQLException {
            return wrap(super.getConnection());
        }

        @Override
        public Connection getConnection(String username, String password) throws SQLException {
            return wrap(super.getConnection(username, password));
        }

        private Connection wrap(Connection raw) {
            return new CountingConnection(raw);
        }

        private final class CountingConnection implements Connection {
            private final Connection delegate;

            CountingConnection(Connection delegate) {
                this.delegate = delegate;
            }

            @Override
            public PreparedStatement prepareStatement(String sql) throws SQLException {
                count(sql);
                return delegate.prepareStatement(sql);
            }

            @Override
            public PreparedStatement prepareStatement(String sql, int autoGeneratedKeys) throws SQLException {
                count(sql);
                return delegate.prepareStatement(sql, autoGeneratedKeys);
            }

            @Override
            public PreparedStatement prepareStatement(String sql, int[] columnIndexes) throws SQLException {
                count(sql);
                return delegate.prepareStatement(sql, columnIndexes);
            }

            @Override
            public PreparedStatement prepareStatement(String sql, String[] columnNames) throws SQLException {
                count(sql);
                return delegate.prepareStatement(sql, columnNames);
            }

            @Override
            public PreparedStatement prepareStatement(String sql, int resultSetType, int resultSetConcurrency)
                    throws SQLException {
                count(sql);
                return delegate.prepareStatement(sql, resultSetType, resultSetConcurrency);
            }

            @Override
            public PreparedStatement prepareStatement(
                    String sql, int resultSetType, int resultSetConcurrency, int resultSetHoldability)
                    throws SQLException {
                count(sql);
                return delegate.prepareStatement(sql, resultSetType, resultSetConcurrency, resultSetHoldability);
            }

            @Override
            public <T> T unwrap(Class<T> iface) throws SQLException {
                if (iface.isInstance(this)) {
                    return iface.cast(this);
                }
                return delegate.unwrap(iface);
            }

            @Override
            public boolean isWrapperFor(Class<?> iface) throws SQLException {
                return iface.isInstance(this) || delegate.isWrapperFor(iface);
            }

            // Remaining Connection methods delegate unchanged.
            @Override
            public java.sql.Statement createStatement() throws SQLException {
                return delegate.createStatement();
            }

            @Override
            public java.sql.CallableStatement prepareCall(String sql) throws SQLException {
                return delegate.prepareCall(sql);
            }

            @Override
            public String nativeSQL(String sql) throws SQLException {
                return delegate.nativeSQL(sql);
            }

            @Override
            public void setAutoCommit(boolean autoCommit) throws SQLException {
                delegate.setAutoCommit(autoCommit);
            }

            @Override
            public boolean getAutoCommit() throws SQLException {
                return delegate.getAutoCommit();
            }

            @Override
            public void commit() throws SQLException {
                delegate.commit();
            }

            @Override
            public void rollback() throws SQLException {
                delegate.rollback();
            }

            @Override
            public void close() throws SQLException {
                delegate.close();
            }

            @Override
            public boolean isClosed() throws SQLException {
                return delegate.isClosed();
            }

            @Override
            public java.sql.DatabaseMetaData getMetaData() throws SQLException {
                return delegate.getMetaData();
            }

            @Override
            public void setReadOnly(boolean readOnly) throws SQLException {
                delegate.setReadOnly(readOnly);
            }

            @Override
            public boolean isReadOnly() throws SQLException {
                return delegate.isReadOnly();
            }

            @Override
            public void setCatalog(String catalog) throws SQLException {
                delegate.setCatalog(catalog);
            }

            @Override
            public String getCatalog() throws SQLException {
                return delegate.getCatalog();
            }

            @Override
            public void setTransactionIsolation(int level) throws SQLException {
                delegate.setTransactionIsolation(level);
            }

            @Override
            public int getTransactionIsolation() throws SQLException {
                return delegate.getTransactionIsolation();
            }

            @Override
            public java.sql.SQLWarning getWarnings() throws SQLException {
                return delegate.getWarnings();
            }

            @Override
            public void clearWarnings() throws SQLException {
                delegate.clearWarnings();
            }

            @Override
            public java.sql.Statement createStatement(int resultSetType, int resultSetConcurrency) throws SQLException {
                return delegate.createStatement(resultSetType, resultSetConcurrency);
            }

            @Override
            public java.sql.CallableStatement prepareCall(String sql, int resultSetType, int resultSetConcurrency)
                    throws SQLException {
                return delegate.prepareCall(sql, resultSetType, resultSetConcurrency);
            }

            @Override
            public java.util.Map<String, Class<?>> getTypeMap() throws SQLException {
                return delegate.getTypeMap();
            }

            @Override
            public void setTypeMap(java.util.Map<String, Class<?>> map) throws SQLException {
                delegate.setTypeMap(map);
            }

            @Override
            public void setHoldability(int holdability) throws SQLException {
                delegate.setHoldability(holdability);
            }

            @Override
            public int getHoldability() throws SQLException {
                return delegate.getHoldability();
            }

            @Override
            public java.sql.Savepoint setSavepoint() throws SQLException {
                return delegate.setSavepoint();
            }

            @Override
            public java.sql.Savepoint setSavepoint(String name) throws SQLException {
                return delegate.setSavepoint(name);
            }

            @Override
            public void rollback(java.sql.Savepoint savepoint) throws SQLException {
                delegate.rollback(savepoint);
            }

            @Override
            public void releaseSavepoint(java.sql.Savepoint savepoint) throws SQLException {
                delegate.releaseSavepoint(savepoint);
            }

            @Override
            public java.sql.Statement createStatement(int resultSetType, int resultSetConcurrency, int resultSetHoldability)
                    throws SQLException {
                return delegate.createStatement(resultSetType, resultSetConcurrency, resultSetHoldability);
            }

            @Override
            public java.sql.CallableStatement prepareCall(
                    String sql, int resultSetType, int resultSetConcurrency, int resultSetHoldability)
                    throws SQLException {
                return delegate.prepareCall(sql, resultSetType, resultSetConcurrency, resultSetHoldability);
            }

            @Override
            public java.sql.Clob createClob() throws SQLException {
                return delegate.createClob();
            }

            @Override
            public java.sql.Blob createBlob() throws SQLException {
                return delegate.createBlob();
            }

            @Override
            public java.sql.NClob createNClob() throws SQLException {
                return delegate.createNClob();
            }

            @Override
            public java.sql.SQLXML createSQLXML() throws SQLException {
                return delegate.createSQLXML();
            }

            @Override
            public boolean isValid(int timeout) throws SQLException {
                return delegate.isValid(timeout);
            }

            @Override
            public void setClientInfo(String name, String value) throws java.sql.SQLClientInfoException {
                delegate.setClientInfo(name, value);
            }

            @Override
            public void setClientInfo(java.util.Properties properties) throws java.sql.SQLClientInfoException {
                delegate.setClientInfo(properties);
            }

            @Override
            public String getClientInfo(String name) throws SQLException {
                return delegate.getClientInfo(name);
            }

            @Override
            public java.util.Properties getClientInfo() throws SQLException {
                return delegate.getClientInfo();
            }

            @Override
            public java.sql.Array createArrayOf(String typeName, Object[] elements) throws SQLException {
                return delegate.createArrayOf(typeName, elements);
            }

            @Override
            public java.sql.Struct createStruct(String typeName, Object[] attributes) throws SQLException {
                return delegate.createStruct(typeName, attributes);
            }

            @Override
            public void setSchema(String schema) throws SQLException {
                delegate.setSchema(schema);
            }

            @Override
            public String getSchema() throws SQLException {
                return delegate.getSchema();
            }

            @Override
            public void abort(java.util.concurrent.Executor executor) throws SQLException {
                delegate.abort(executor);
            }

            @Override
            public void setNetworkTimeout(java.util.concurrent.Executor executor, int milliseconds) throws SQLException {
                delegate.setNetworkTimeout(executor, milliseconds);
            }

            @Override
            public int getNetworkTimeout() throws SQLException {
                return delegate.getNetworkTimeout();
            }
        }

        private void count(String sql) {
            String normalized = sql.stripLeading().toLowerCase(Locale.ROOT);
            if (normalized.startsWith("insert")) {
                inserts.incrementAndGet();
            } else if (normalized.startsWith("select") || normalized.startsWith("with")) {
                selects.incrementAndGet();
            } else if (normalized.startsWith("update")) {
                updates.incrementAndGet();
            }
        }
    }
}
