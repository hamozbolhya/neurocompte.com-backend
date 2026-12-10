package com.pacioli.core.DTO;

import lombok.Data;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Data
@Schema(description = "Nom d’un rôle et permissions associées.")
public class RoleRequest {
    @Schema(description = "Nom du rôle.", example = "Utilisateur")
    private String name; // Name of the role
    @Schema(description = "IDs des permissions à affecter lors de la création ; ignorés lors du renommage.")
    private List<String> permissionIds; // List of permission IDs to associate with the role
}
