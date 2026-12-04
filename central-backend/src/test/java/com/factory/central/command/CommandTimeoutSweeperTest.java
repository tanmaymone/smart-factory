package com.factory.central.command;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.factory.central.stream.CommandStreamSink;
import com.factory.central.stream.CommandUpdateEvent;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;

@Tag("SF-M44-03")
class CommandTimeoutSweeperTest {

  private static final Instant NOW = Instant.parse("2026-11-29T08:00:00Z");

  @Test
  void sweeperTransitionsExpiredDispatchedAndPublishesSse() {
    CommandAuditLogRepository repo = mock(CommandAuditLogRepository.class);
    CommandAuditWriter writer = mock(CommandAuditWriter.class);
    CommandStreamSink sink = mock(CommandStreamSink.class);
    CommandProperties props = new CommandProperties();
    props.setTimeoutMs(30_000);

    UUID id = UUID.randomUUID();
    CommandAuditLog row =
            new CommandAuditLog(
                    id,
                    "INDORE",
                    "LINE-01",
                    "VALVE_101_POS",
                    "50",
                    null,
                    "operator",
                    "test",
                    CommandStatus.VALIDATED_DISPATCHED,
                    null,
                    NOW.minusSeconds(35));

    when(repo.findExpiredDispatched(eq(NOW.minusMillis(30_000)), any(Pageable.class)))
        .thenReturn(List.of(row));
    when(writer.transitionFromDispatched(
            eq(id), eq(CommandStatus.TIMEOUT), eq(null), any(String.class), eq(NOW)))
        .thenReturn(1);

    CommandTimeoutSweeper sweeper =
            new CommandTimeoutSweeper(
                    repo,
                    writer,
                    sink,
                    props,
                    new SimpleMeterRegistry(),
                    Clock.fixed(NOW, ZoneOffset.UTC),
                    new CommandOutcomeNotifier(List.of()));

    assertThat(sweeper.sweepExpired(NOW)).isEqualTo(1);

    ArgumentCaptor<CommandUpdateEvent> event = ArgumentCaptor.forClass(CommandUpdateEvent.class);
    verify(sink).publishCommand(event.capture());
    assertThat(event.getValue().status()).isEqualTo(CommandUpdateEvent.Status.TIMEOUT);
    assertThat(event.getValue().appliedValue()).isNull();
  }
}