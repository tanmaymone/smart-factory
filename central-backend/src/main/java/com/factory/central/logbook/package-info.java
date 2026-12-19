@org.springframework.modulith.ApplicationModule(
        type = org.springframework.modulith.ApplicationModule.Type.CLOSED,
        allowedDependencies = {"registry", "access", "command", "ingestion", "trend", "exportgate"})
package com.factory.central.logbook;