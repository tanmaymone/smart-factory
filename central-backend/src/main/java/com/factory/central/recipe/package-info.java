@org.springframework.modulith.ApplicationModule(
        type = org.springframework.modulith.ApplicationModule.Type.CLOSED,
        allowedDependencies = {
            "registry",
            "access",
            "cache",
            "ingestion",
            "stream",
            "quality",
            "command",
            "command :: audit-read"
        })
package com.factory.central.recipe;
