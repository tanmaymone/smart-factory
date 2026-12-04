package com.factory.central.recipe.web;

import com.factory.central.recipe.service.RecipeBacktestService;
import com.factory.central.recipe.web.dto.RecipeBacktestDtos.RecipeBacktestResponse;
import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/recipes/versions")
public class RecipeBacktestController {

    private final RecipeBacktestService backtestService;

    public RecipeBacktestController(RecipeBacktestService backtestService) {
        this.backtestService = backtestService;
    }

    @PostMapping("/{versionId}/backtest")
    public RecipeBacktestResponse backtest(
            @PathVariable UUID versionId, @RequestParam UUID batchRunId) {
        return backtestService.runBacktest(versionId, batchRunId);
    }
}