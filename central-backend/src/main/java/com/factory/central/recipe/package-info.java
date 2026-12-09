@org.springframework.modulith.ApplicationModule(
        type = org.springframework.modulith.ApplicationModule.Type.CLOSED,
        allowedDependencies = {
            "registry",
            "access",
            "logbook",
            "cache",
            "ingestion",
            "ingestion :: telemetry-read",
            "stream",
            "quality",
            "command",
            "command :: audit-read"
        })
package com.factory.central.recipe;