package com.factory.central.command;

public interface CommandOutcomeListener {

    void onCommandTerminalOutcome(CommandOutcomeEvent event);
}