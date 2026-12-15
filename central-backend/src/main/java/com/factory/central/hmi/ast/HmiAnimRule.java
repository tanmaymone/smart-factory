package com.factory.central.hmi.ast;

public record HmiAnimRule(HmiCompareOp op, String tagCode, Double value, Double valueTo, HmiAnimEffect effect) {}