@org.springframework.modulith.ApplicationModule(
        type = org.springframework.modulith.ApplicationModule.Type.CLOSED,
        allowedDependencies = {"registry", "access", "logbook", "cache", "ingestion", "stream", "quality", "command"})
package com.factory.central.recipe;