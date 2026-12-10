package com.pacioli.core.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.media.Content;


import com.pacioli.core.services.ConfigurationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Tag(name = "Configuration", description = "Paramètres applicatifs et rafraîchissement du cache de configuration.")
@RestController
@RequestMapping("/api/configurations")
@RequiredArgsConstructor
public class ConfigurationController {

    private final ConfigurationService configurationService;

    @Operation(operationId = "configuration_getAllConfigurations_get", summary = "Lister les configurations",
            description = "Retourne un objet JSON associant chaque clé à sa valeur texte.")
    @GetMapping
    @PreAuthorize("hasRole('PACIOLI')") // Only PACIOLI can access
    public ResponseEntity<Map<String, String>> getAllConfigurations() {
        return ResponseEntity.ok(configurationService.getAllConfigurations());
    }

    @Operation(operationId = "configuration_getConfiguration_get_key", summary = "Consulter une configuration",
            description = "Retourne key et value ; retourne 404 si la clé est inconnue.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "404", description = "Ressource introuvable")
    })
    @GetMapping("/{key}")
    @PreAuthorize("hasRole('PACIOLI')") // Only PACIOLI can access
    public ResponseEntity<Map<String, String>> getConfiguration(@PathVariable String key) {
        String value = configurationService.getConfigValue(key, null);
        if (value == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(Map.of("key", key, "value", value));
    }

    @Operation(operationId = "configuration_updateConfiguration_put_key", summary = "Modifier une configuration",
            description = "Le corps contient value et updatedBy. Retourne un message, la clé et la nouvelle valeur.")
    @PutMapping("/{key}")
    @PreAuthorize("hasRole('PACIOLI')") // Only PACIOLI can access
    public ResponseEntity<?> updateConfiguration(
            @PathVariable String key,
            @RequestBody UpdateConfigRequest request) {

        configurationService.updateConfig(key, request.getValue(), request.getUpdatedBy());
        return ResponseEntity.ok(Map.of(
                "message", "Configuration updated successfully",
                "key", key,
                "value", request.getValue()
        ));
    }

    @Operation(operationId = "configuration_refreshCache_post_refresh_cache", summary = "Rafraîchir le cache de configuration",
            description = "Recharge les paramètres depuis leur source de stockage.")
    @PostMapping("/refresh-cache")
    @PreAuthorize("hasRole('PACIOLI')") // Only PACIOLI can access
    public ResponseEntity<?> refreshCache() {
        configurationService.forceRefreshCache();
        return ResponseEntity.ok(Map.of("message", "Configuration cache refreshed"));
    }

    // DTO for update requests
    public static class UpdateConfigRequest {
        private String value;
        private String updatedBy;

        // Getters and setters
        public String getValue() { return value; }
        public void setValue(String value) { this.value = value; }
        public String getUpdatedBy() { return updatedBy; }
        public void setUpdatedBy(String updatedBy) { this.updatedBy = updatedBy; }
    }
}