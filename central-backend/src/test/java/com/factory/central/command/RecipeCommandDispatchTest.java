package com.factory.central.command;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.mqtt.MqttPublishException;
import com.factory.central.mqtt.MqttPublisher;
import com.factory.central.registry.Protocol;
import com.factory.central.registry.RegistryLivenessService;
import com.factory.central.registry.TagDataType;
import com.factory.central.registry.TagMapping;
import com.factory.central.stream.CommandStreamSink;
import com.factory.central.stream.CommandUpdateEvent;
import com.factory.central.stream.CriticalWriteStreamSink;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

@Tag("SF-M6R")
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RecipeCommandDispatchTest {

    @Mock private CommandTagResolver tagResolver;
    @Mock private LatestTagCache latestTagCache;
    @Mock private RegistryLivenessService livenessService;
    @Mock private InterlockEvaluator interlockEvaluator;
    @Mock private CommandAuditWriter auditWriter;
    @Mock private CommandAuditJdbcRepository auditLogRepository;
    @Mock private CommandRejectionRecorder rejectionRecorder;
    @Mock private MqttPublisher mqttPublisher;
    @Mock private CommandStreamSink commandStreamSink;
    @Mock private CriticalWriteJdbcRepository criticalWriteRepository;
    @Mock private CriticalWriteIdGenerator criticalWriteIdGenerator;
    @Mock private CriticalWriteStreamSink criticalWriteStreamSink;

    private CommandService service;
    private CommandOutcomeListener throwingListener;
    private final Instant now = Instant.parse("2026-12-19T12:00:00Z");
    private TagMapping tag;

    @BeforeEach
    void setUp() {
        when(livenessService.isLive(any(TagMapping.class))).thenReturn(true);
        throwingListener = mock(CommandOutcomeListener.class);
        PlatformTransactionManager txManager = new ImmediateTxManager();
        service = new CommandService(
                tagResolver,
                latestTagCache,
                livenessService,
                interlockEvaluator,
                auditWriter,
                auditLogRepository,
                rejectionRecorder,
                mqttPublisher,
                commandStreamSink,
                new ObjectMapper().findAndRegisterModules(),
                Clock.fixed(now, ZoneOffset.UTC),
                new TransactionTemplate(txManager),
                txManager,
                new CommandOutcomeNotifier(List.of(throwingListener)),
                criticalWriteRepository,
                criticalWriteIdGenerator,
                criticalWriteStreamSink,
                new CommandProperties());
        tag = new TagMapping(
                UUID.randomUUID(),
                "INDORE",
                "LINE-01",
                "VALVE_101_POS",
                "valve",
                Protocol.OPC_UA,
                "opc.tcp://localhost",
                "nsu=http://www.prosysopc.com/OPCUA/SimulationNodes/;i=1001",
                TagDataType.FLOAT,
                "%",
                true,
                0.0,
                100.0,
                0.5,
                null,
                null,
                null,
                null,
                null);
        when(tagResolver.resolve(any())).thenReturn(tag);
        when(latestTagCache.get(any(), any(), any())).thenReturn(Optional.empty());
        when(interlockEvaluator.evaluate(any(), any())).thenReturn(Optional.empty());
        when(auditLogRepository.hasInFlightCommand(any(), any(), any())).thenReturn(false);
        when(auditLogRepository.insert(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void commandUpdateValidatedDispatchedEmittedBeforeMqtt() throws Exception {
        RecipeCommandResult result = service.executeRecipeCommand(recipeRequest());
        assertThat(result).isInstanceOf(RecipeCommandResult.Dispatched.class);

        InOrder order = inOrder(commandStreamSink, mqttPublisher);
        ArgumentCaptor<CommandUpdateEvent> captor = ArgumentCaptor.forClass(CommandUpdateEvent.class);
        order.verify(commandStreamSink).publishCommand(captor.capture());
        order.verify(mqttPublisher).publish(any(), any());
        assertThat(captor.getValue().status()).isEqualTo(CommandUpdateEvent.Status.VALIDATED_DISPATCHED);
    }

    @Test
    void mqttPublishFailureCasCommitsFailedEdgeBeforeSseAndNotifier() throws Exception {
        doThrow(new MqttPublishException("broker down")).when(mqttPublisher).publish(any(), any());
        when(auditLogRepository.transitionFromDispatched(any(), any(), any(), any(), any())).thenReturn(1);

        RecipeCommandResult result = service.executeRecipeCommand(recipeRequest());
        assertThat(result).isInstanceOf(RecipeCommandResult.Dispatched.class);

        InOrder order = inOrder(commandStreamSink, mqttPublisher, auditLogRepository, throwingListener);
        order.verify(commandStreamSink).publishCommand(any());
        order.verify(mqttPublisher).publish(any(), any());
        order.verify(auditLogRepository)
                .transitionFromDispatched(any(), org.mockito.ArgumentMatchers.eq("FAILED_EDGE"), any(), any(), any());
        ArgumentCaptor<CommandUpdateEvent> captor = ArgumentCaptor.forClass(CommandUpdateEvent.class);
        order.verify(commandStreamSink, org.mockito.Mockito.atLeastOnce()).publishCommand(captor.capture());
        assertThat(captor.getAllValues().get(captor.getAllValues().size() - 1).status())
                .isEqualTo(CommandUpdateEvent.Status.FAILED_EDGE);
        order.verify(throwingListener).onCommandTerminalOutcome(any());
    }

    @Test
    void notifierFailureDoesNotRollBackFailedEdge() throws Exception {
        doThrow(new MqttPublishException("broker down")).when(mqttPublisher).publish(any(), any());
        when(auditLogRepository.transitionFromDispatched(any(), any(), any(), any(), any())).thenReturn(1);
        doThrow(new RuntimeException("listener boom")).when(throwingListener).onCommandTerminalOutcome(any());

        RecipeCommandResult result = service.executeRecipeCommand(recipeRequest());
        assertThat(result).isInstanceOf(RecipeCommandResult.Dispatched.class);
        org.mockito.Mockito.verify(auditLogRepository)
                .transitionFromDispatched(any(), org.mockito.ArgumentMatchers.eq("FAILED_EDGE"), any(), any(), any());
        ArgumentCaptor<CommandUpdateEvent> captor = ArgumentCaptor.forClass(CommandUpdateEvent.class);
        org.mockito.Mockito.verify(commandStreamSink, org.mockito.Mockito.atLeast(2)).publishCommand(captor.capture());
        assertThat(captor.getAllValues())
                .extracting(CommandUpdateEvent::status)
                .contains(CommandUpdateEvent.Status.VALIDATED_DISPATCHED, CommandUpdateEvent.Status.FAILED_EDGE);
    }

    private RecipeCommandRequest recipeRequest() throws Exception {
        UUID recipeId = UUID.fromString("11111111-1111-4111-8111-111111111111");
        UUID versionId = UUID.fromString("22222222-2222-4222-8222-222222222222");
        return new RecipeCommandRequest(
                "INDORE",
                "LINE-01",
                null,
                "VALVE_101_POS",
                new ObjectMapper().readTree("35.0"),
                "system:recipe:TEMP-HIGH:v1",
                "Live recipe TEMP-HIGH",
                CommandProvenance.recipeAuto(recipeId, versionId),
                now);
    }

    private static final class ImmediateTxManager implements PlatformTransactionManager {
        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) {}

        @Override
        public void rollback(TransactionStatus status) {}
    }
}
