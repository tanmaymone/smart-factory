package com.factory.central.hmi.web;

import com.factory.central.access.ActorContextHolder;
import com.factory.central.hmi.service.HmiScreenService;
import com.factory.central.hmi.web.dto.HmiDtos;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/hmi")
public class HmiScreenController {

    private final HmiScreenService screenService;

    public HmiScreenController(HmiScreenService screenService) {
        this.screenService = screenService;
    }

    @GetMapping("/screens")
    public List<HmiDtos.HmiScreenResponse> listScreens(
            @RequestParam String siteId, @RequestParam String lineId) {
        return screenService.listScreens(siteId, lineId);
    }

    @PostMapping("/screens")
    @ResponseStatus(HttpStatus.CREATED)
    public HmiDtos.HmiScreenResponse createScreen(@Valid @RequestBody HmiDtos.HmiScreenCreateRequest request) {
        return screenService.createScreen(request, ActorContextHolder.current().actorId());
    }

    @GetMapping("/screens/{screenId}")
    public HmiDtos.HmiScreenResponse getScreen(@PathVariable UUID screenId) {
        return screenService.getScreen(screenId);
    }

    @PatchMapping("/screens/{screenId}")
    public HmiDtos.HmiScreenResponse patchScreen(
            @PathVariable UUID screenId, @Valid @RequestBody HmiDtos.HmiScreenPatchRequest request) {
        return screenService.patchScreen(screenId, request);
    }

    @DeleteMapping("/screens/{screenId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteScreen(@PathVariable UUID screenId) {
        screenService.deleteScreen(screenId);
    }

    @GetMapping("/runtime")
    public HmiDtos.HmiRuntimeResponse runtime(
            @RequestParam String siteId,
            @RequestParam String lineId,
            @RequestParam(required = false) String screenCode) {
        return screenService.runtime(siteId, lineId, screenCode);
    }
}