package com.factory.central.recipe.rule.ast;

import java.util.List;

public record GroupCondition(String type, List<RuleCondition> conditions) implements RuleCondition {}