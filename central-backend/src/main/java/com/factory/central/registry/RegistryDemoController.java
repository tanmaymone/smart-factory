package com.factory.central.registry;

import com.factory.central.access.ActorContextHolder;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/registry/demo")
public class RegistryDemoController {

    private final RegistryScopeDeleteService scopeDeleteService;

    public RegistryDemoController(RegistryScopeDeleteService scopeDeleteService) {
        this.scopeDeleteService = scopeDeleteService;
    }

    @PostMapping("/clear")
    public ResponseEntity<Void> clearDemoData() {
        scopeDeleteService.clearDemoData(ActorContextHolder.current());
        return ResponseEntity.noContent().build();
    }
}