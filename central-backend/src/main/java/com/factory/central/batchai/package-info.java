@org.springframework.modulith.ApplicationModule(
        type = org.springframework.modulith.ApplicationModule.Type.CLOSED,
        allowedDependencies = {
            "access",
            "registry",
            "cache",
            "quality",
            "recipe",
            "logbook",
            "command :: audit-read",
            "ingestion :: telemetry-read"
        })
package com.factory.central.batchai;