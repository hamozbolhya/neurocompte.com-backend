package com.pacioli.core.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.media.Content;


import com.pacioli.core.models.Permission;
import com.pacioli.core.services.serviceImp.PermissionServiceImpl;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "Permissions", description = "Référentiel des permissions applicatives.")
@RestController
@CrossOrigin("*")
@RequestMapping("/permissions")
public class PermissionsController {

    private final PermissionServiceImpl permissionService;

    PermissionsController(PermissionServiceImpl permissionService) {
        this.permissionService = permissionService;
    }

    @Operation(operationId = "permissions_getAllPermissions_get", summary = "Lister les permissions",
            description = "Retourne toutes les permissions disponibles pour composer les rôles.")
    @GetMapping
    public List<Permission> getAllPermissions() {
        return permissionService.getAllPermissions();
    }
}
