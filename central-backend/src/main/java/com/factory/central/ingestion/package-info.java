@org.springframework.modulith.ApplicationModule(
        type = org.springframework.modulith.ApplicationModule.Type.CLOSED,
        allowedDependencies = {"registry", "mqtt", "cache", "quality", "trend", "exportgate"})
package com.factory.central.ingestion;
