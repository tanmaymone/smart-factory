package com.factory.central.recipe.web;

import com.factory.central.access.ActorContextHolder;
import com.factory.central.recipe.service.RecipeDemoSeedService;
import com.factory.central.recipe.web.dto.RecipeDemoDtos.RecipeDemoSeedRequest;
import com.factory.central.recipe.web.dto.RecipeDemoDtos.RecipeDemoSeedResponse;
import com.factory.central.recipe.web.dto.RecipeDemoDtos.RecipeDemoStatusResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/recipes/demo")
public class RecipeDemoController {

    private final RecipeDemoSeedService seedService;

    public RecipeDemoController(RecipeDemoSeedService seedService) {
        this.seedService = seedService;
    }

    @GetMapping("/status")
    public RecipeDemoStatusResponse status() {
        return seedService.status();
    }

    @PostMapping("/seed")
    public ResponseEntity<RecipeDemoSeedResponse> seed(@Valid @RequestBody RecipeDemoSeedRequest request) {
        RecipeDemoSeedService.SeedOutcome outcome =
                seedService.seed(request.siteId(), request.lineId(), ActorContextHolder.current().actorId());
        HttpStatus http = outcome.recipeCreatedThisCall() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(http).body(outcome.response());
    }
}