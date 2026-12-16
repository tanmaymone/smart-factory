package com.factory.central.hmi.ast;

import java.util.Set;

public final class HmiWidgetTypes {

    public static final Set<String> KNOWN = Set.of(
            "IO_FIELD",
            "TANK_LEVEL",
            "SYMBOL",
            "PIPE",
            "STATUS_LAMP",
            "ACTION_BUTTON",
            "MINI_SPARKLINE",
            "STATIC_TEXT_BOX",
            "WRITE_FIELD");

    private HmiWidgetTypes() {}
}