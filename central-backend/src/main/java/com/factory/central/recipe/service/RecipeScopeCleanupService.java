package com.factory.central.recipe.service;

import com.factory.central.recipe.domain.Recipe;
import com.factory.central.recipe.persistence.RecipeJdbcRepository;
import com.factory.central.recipe.signal.LineSignalEngine;
import com.factory.central.registry.RecipeScopeCleanup;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.context.annotation.Lazy;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class RecipeScopeCleanupService implements RecipeScopeCleanup {

    private final RecipeJdbcRepository recipeRepository;
    private final LineSignalEngine lineSignalEngine;

    public RecipeScopeCleanupService(
            RecipeJdbcRepository recipeRepository, @Lazy LineSignalEngine lineSignalEngine) {
        this.recipeRepository = recipeRepository;
        this.lineSignalEngine = lineSignalEngine;
    }

    @Override
    @Transactional(readOnly = true)
    public long recipeCount(String siteId, @Nullable String lineId) {
        return recipeRepository.countByScope(siteId, lineId);
    }

    @Override
    @Transactional
    public void purgeScope(String siteId, @Nullable String lineId) {
        List<Recipe> affected = lineId == null
                ? recipeRepository.listAllLive().stream()
                        .filter(r -> siteId.equals(r.siteId()))
                        .toList()
                : recipeRepository.listBySiteLine(siteId, lineId);
        Set<String> lines = new HashSet<>();
        for (Recipe recipe : affected) {
            lines.add(recipe.lineId());
        }
        recipeRepository.purgeScope(siteId, lineId);
        afterCommit(() -> {
            if (lineId != null) {
                lineSignalEngine.reconcileLine(siteId, lineId);
            } else {
                for (String line : lines) {
                    lineSignalEngine.reconcileLine(siteId, line);
                }
            }
        });
    }

    private static void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
            return;
        }
        action.run();
    }
}
