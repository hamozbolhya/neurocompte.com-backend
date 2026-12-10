package com.pacioli.core.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.media.Content;



import com.pacioli.core.DTO.RoleRequest;
import com.pacioli.core.models.Role;
import com.pacioli.core.services.RoleService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Tag(name = "Rôles", description = "Rôles applicatifs et permissions associées.")
@RestController
@RequestMapping("/roles")
public class RoleController {

    @Autowired
    private RoleService roleService;

    @Operation(operationId = "role_fetchRoles_get", summary = "Lister les rôles",
            description = "Retourne les rôles et les permissions associées.")
    @GetMapping
    public List<Role> fetchRoles(){
        return roleService.getAllRoles();
    }

    // Endpoint to create a new role with associated permissions
    @Operation(operationId = "role_createRole_post", summary = "Créer un rôle avec ses permissions",
            description = "Le corps contient name et permissionIds, une liste d’identifiants de permissions.")
    @PostMapping
    public ResponseEntity<Role> createRole(@RequestBody RoleRequest roleRequest) {
        Role createdRole = roleService.createRole(roleRequest.getName(),
                Objects.requireNonNull(roleRequest.getPermissionIds(), "permissionIds"));
        return ResponseEntity.ok(createdRole);
    }

    // Endpoint to update an existing role by ID
    @Operation(operationId = "role_updateRole_put_id", summary = "Renommer un rôle",
            description = "L’identifiant du rôle est un UUID. Cette route lit name ; permissionIds n’est pas mis à jour.")
    @PutMapping("/{id}")
    public ResponseEntity<Role> updateRole(
            @PathVariable UUID id,
            @RequestBody RoleRequest roleRequest) {
        Role updatedRole = roleService.updateRole(Objects.requireNonNull(id, "id"), roleRequest.getName());
                //, roleRequest.getPermissionIds()

        return ResponseEntity.ok(updatedRole);
    }

}
