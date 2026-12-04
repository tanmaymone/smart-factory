@org.springframework.modulith.ApplicationModule(
        type = org.springframework.modulith.ApplicationModule.Type.CLOSED,
        allowedDependencies = {
            "access",
            "registry",
            "cache",
            "quality",
            "recipe",
            "logbook",
            "stream",
            "command :: audit-read",
            "command :: ai-spi",
            "ingestion :: telemetry-read"
        })
package com.factory.central.batchai;