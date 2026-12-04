package com.factory.central.batchai.web;

import com.factory.central.access.ActorContextHolder;
import com.factory.central.batchai.service.GoldenBatchProfileService;
import com.factory.central.batchai.web.dto.GoldenBatchProfileDtos.CreateGoldenBatchProfileRequest;
import com.factory.central.batchai.web.dto.GoldenBatchProfileDtos.GoldenBatchProfileResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/batch-ai/golden-profiles")
public class GoldenBatchProfileController {

    private final GoldenBatchProfileService profileService;

    public GoldenBatchProfileController(GoldenBatchProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping
    public List<GoldenBatchProfileResponse> list(
            @RequestParam UUID recipeVersionId,
            @RequestParam(defaultValue = "false") boolean activeOnly) {
        return profileService.list(recipeVersionId, activeOnly);
    }

    @GetMapping("/{profileId}")
    public GoldenBatchProfileResponse get(@PathVariable UUID profileId) {
        return profileService.get(profileId);
    }

    @PostMapping
    public ResponseEntity<GoldenBatchProfileResponse> create(@Valid @RequestBody CreateGoldenBatchProfileRequest request) {
        GoldenBatchProfileResponse created =
                profileService.create(request, ActorContextHolder.current().actorId());
        return ResponseEntity.created(URI.create("/api/batch-ai/golden-profiles/" + created.id()))
                .body(created);
    }

    @PostMapping("/{profileId}/activate")
    public GoldenBatchProfileResponse activate(@PathVariable UUID profileId) {
        return profileService.activate(profileId, ActorContextHolder.current().actorId());
    }

    @PostMapping("/{profileId}/deactivate")
    public GoldenBatchProfileResponse deactivate(@PathVariable UUID profileId) {
        return profileService.deactivate(profileId, ActorContextHolder.current().actorId());
    }
}