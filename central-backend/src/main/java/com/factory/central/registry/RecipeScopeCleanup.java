package com.factory.central.registry;

import org.springframework.lang.Nullable;

public interface RecipeScopeCleanup {

    long recipeCount(String siteId, @Nullable String lineId);

    void purgeScope(String siteId, @Nullable String lineId);
}
