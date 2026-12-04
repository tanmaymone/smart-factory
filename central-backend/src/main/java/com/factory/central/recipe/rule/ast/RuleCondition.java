package com.factory.central.recipe.rule.ast;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type", visible = true)
@JsonSubTypes({
    @JsonSubTypes.Type(value = GroupCondition.class, name = "ALL"),
    @JsonSubTypes.Type(value = GroupCondition.class, name = "ANY"),
    @JsonSubTypes.Type(value = PredicateCondition.class, name = "PREDICATE")
})
public sealed interface RuleCondition permits GroupCondition, PredicateCondition {}