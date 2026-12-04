package com.factory.central.recipe.rule;

import com.factory.central.recipe.signal.LineKey;

/** Wraps rule eval work so the pool reject handler can reset dwell by {@link LineKey}. */
public record RuleEvalRunnable(LineKey lineKey, Runnable delegate) implements Runnable {
    @Override
    public void run() {
        delegate.run();
    }
}