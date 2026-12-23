@org.springframework.modulith.ApplicationModule(
        type = org.springframework.modulith.ApplicationModule.Type.CLOSED,
        allowedDependencies = {
            "registry",
            "access",
            "ingestion :: telemetry-read",
            "exportgate"
        })
package com.factory.central.report;