@org.springframework.modulith.ApplicationModule(
        type = org.springframework.modulith.ApplicationModule.Type.CLOSED,
        allowedDependencies = {
            "access",
            "registry",
            "quality",
            "ingestion :: telemetry-read",
            "command :: audit-read",
            "logbook :: shift-read",
            "recipe :: shift-read",
            "exportgate"
        })
package com.factory.central.shiftreport;