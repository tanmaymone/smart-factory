package com.factory.central.command;

import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class CommandOutcomeNotifier {

    private final List<CommandOutcomeListener> listeners;

    public CommandOutcomeNotifier(List<CommandOutcomeListener> listeners) {
        this.listeners = listeners == null ? List.of() : listeners;
    }

    public void notifyTerminal(CommandOutcomeEvent event) {
        if (event == null || event.originType() != CommandOriginType.RECIPE_AUTO) {
            return;
        }
        CommandStatus status = event.status();
        if (status == CommandStatus.ACKED
                || status == CommandStatus.REJECTED_VALIDATION
                || status == CommandStatus.REJECTED_INTERLOCK
                || status == CommandStatus.FAILED_EDGE
                || status == CommandStatus.TIMEOUT) {
            for (CommandOutcomeListener listener : listeners) {
                try {
                    listener.onCommandTerminalOutcome(event);
                } catch (RuntimeException ignored) {
                    // Terminal audit status is already committed; a listener fault must not undo it.
                }
            }
        }
    }
}
