package com.factory.central.recipe.service;

import com.factory.central.recipe.domain.RuleExecutionMode;
import com.factory.central.recipe.rule.ast.RuleAstValidator;
import com.factory.central.recipe.service.backtest.RecipeBacktestLoadService;
import com.factory.central.recipe.service.backtest.RecipeBacktestLoadService.LoadedBacktestContext;
import com.factory.central.recipe.service.backtest.RecipeBacktestReplayer;
import com.factory.central.recipe.service.backtest.RecipeBacktestReplayer.ReplayResult;
import com.factory.central.recipe.web.dto.RecipeBacktestDtos.RecipeBacktestResponse;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class RecipeBacktestService {

    private final RecipeBacktestLoadService loadService;
    private final com.factory.central.recipe.RecipeProperties properties;
    private final RuleAstValidator astValidator;

    public RecipeBacktestService(
            RecipeBacktestLoadService loadService,
            com.factory.central.recipe.RecipeProperties properties,
            RuleAstValidator astValidator) {
        this.loadService = loadService;
        this.properties = properties;
        this.astValidator = astValidator;
    }

    public RecipeBacktestResponse runBacktest(UUID recipeVersionId, UUID batchRunId) {
        LoadedBacktestContext loaded = loadService.load(recipeVersionId, batchRunId);
        ReplayResult replay = RecipeBacktestReplayer.replay(loaded, properties, astValidator);
        return new RecipeBacktestResponse(
                loaded.version().id(),
                loaded.recipe().id(),
                loaded.recipe().code(),
                loaded.version().versionNumber(),
                loaded.version().status(),
                loaded.batch().id(),
                loaded.batch().batchCode(),
                loaded.batch().recipeVersionId(),
                loaded.batch().siteId(),
                loaded.batch().lineId(),
                RuleExecutionMode.SHADOW,
                replay.window(),
                loaded.phaseAlignment().alignment(),
                loaded.deadbandWarnings(),
                replay.ruleSummaries(),
                replay.triggers());
    }
}