package com.factory.central.recipe.rule.ast;

public record RuleAction(String targetTagCode, Double targetValue, Double maxDeltaPerCommand) {}
