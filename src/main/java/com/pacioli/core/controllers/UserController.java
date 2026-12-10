package com.pacioli.core.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.media.Content;


import com.pacioli.core.DTO.UpdatePasswordRequest;
import com.pacioli.core.DTO.UpdateUserInfoRequest;
import com.pacioli.core.DTO.UserInfo;
import com.pacioli.core.models.User;
import com.pacioli.core.services.UserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Tag(name = "Utilisateurs", description = "Comptes utilisateurs, rôles, rattachements et états de suspension.")
@RestController
@RequestMapping("/users")
public class UserController {
    @Autowired
    private UserService userService;


    @Operation(operationId = "user_fetchUser_get", summary = "Lister les utilisateurs",
            description = "Retourne la liste des UserInfo.")
    @GetMapping
    public List<UserInfo> fetchUser() {
        return userService.getAllUsers();
    }

    @Operation(operationId = "user_createUser_post_create", summary = "Créer un utilisateur",
            description = "Crée un utilisateur à partir de UserInfo. Une erreur de validation retourne un objet avec la clé error.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "400", description = "Paramètre ou contenu invalide")
    })
    @PostMapping("/create")
    public ResponseEntity<?> createUser(@RequestBody UserInfo userInfo) {
        try {
            UserInfo createdUserInfo = userService.createUser(userInfo);
            return ResponseEntity.ok(createdUserInfo);
        } catch (IllegalArgumentException e) {
            // Return error response with French message
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @Operation(operationId = "user_assignRolesToUser_post_userId_roles", summary = "Affecter des rôles à un utilisateur",
            description = "Le corps est un tableau d’identifiants de rôles. Retourne le UserInfo mis à jour.")
    @PostMapping("/{userId}/roles")
    public ResponseEntity<UserInfo> assignRolesToUser(@PathVariable String userId, @RequestBody List<String> roleIds) {
        UserInfo updatedUserInfo = userService.assignRolesToUser(userId,
                Objects.requireNonNull(roleIds, "roleIds"));
        return ResponseEntity.ok(updatedUserInfo);
    }

    @Operation(operationId = "user_assignRoleToUser_post_userId_roles_roleId", summary = "Ajouter un rôle à un utilisateur",
            description = "Les identifiants utilisateur et rôle sont fournis dans le chemin.")
    @PostMapping("/{userId}/roles/{roleId}")
    public User assignRoleToUser(@PathVariable String userId, @PathVariable String roleId) {
        return userService.assignRoleToUser(userId, Objects.requireNonNull(roleId, "roleId"));
    }

    // Remove a role from a user
    @Operation(operationId = "user_removeRoleFromUser_post_userId_roles_roleId_remove", summary = "Retirer un rôle à un utilisateur",
            description = "Utilise POST sur la route /remove, conformément au contrat existant.")
    @PostMapping("/{userId}/roles/{roleId}/remove")
    public User removeRoleFromUser(@PathVariable String userId, @PathVariable String roleId) {
        return userService.removeRoleFromUser(userId, Objects.requireNonNull(roleId, "roleId"));
    }

    @Operation(operationId = "user_getUsersByCabinetId_get_by_cabinet_cabinetId", summary = "Lister les utilisateurs d’un cabinet",
            description = "Retourne les utilisateurs rattachés au cabinet demandé.")
    @GetMapping("/by-cabinet/{cabinetId}")
    public List<User> getUsersByCabinetId(@PathVariable Long cabinetId) {
        return userService.getUsersByCabinetId(Objects.requireNonNull(cabinetId, "cabinetId"));
    }


    @Operation(operationId = "user_updateHoldStatus_put_userId_hold", summary = "Suspendre ou réactiver un utilisateur",
            description = "isHold=true suspend le compte ; false lève la suspension.")
    @PutMapping("/{userId}/hold")
    public ResponseEntity<String> updateHoldStatus(
            @PathVariable UUID userId,
            @RequestParam boolean isHold
    ) {
        userService.updateUserHoldStatus(Objects.requireNonNull(userId, "userId"), isHold);
        return ResponseEntity.ok("Le statut de l'utilisateur a été mis à jour avec succès.");
    }
    @Operation(operationId = "user_updateDeleteStatus_put_userId_delete", summary = "Modifier la suppression logique d’un utilisateur",
            description = "isDelete=true marque le compte comme supprimé ; false enlève ce marquage.")
    @PutMapping("/{userId}/delete")
    public ResponseEntity<String> updateDeleteStatus(
            @PathVariable UUID userId,
            @RequestParam boolean isDelete
    ) {
        userService.updateUserDeleteStatus(Objects.requireNonNull(userId, "userId"), isDelete);
        return ResponseEntity.ok("L'utilisateur est supprimé.");
    }

    @Operation(operationId = "user_updatePassword_put_userId_password", summary = "Définir le mot de passe d’un utilisateur",
            description = "L’utilisateur cible est identifié par UUID ; seul newPassword est lu dans le corps par cette route.")
    @PutMapping("/{userId}/password")
    public ResponseEntity<String> updatePassword(
            @PathVariable UUID userId,
            @RequestBody UpdatePasswordRequest request
    ) {
        userService.updateUserPassword(Objects.requireNonNull(userId, "userId"), request.getNewPassword());
        return ResponseEntity.ok("Mot de passe mis à jour avec succès.");
    }

    @Operation(operationId = "user_updateUserInfo_put_update_userId", summary = "Modifier les informations d’un utilisateur",
            description = "Met à jour username, email et roleId à partir du corps fourni.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "500", description = "Erreur interne ; le corps dépend du gestionnaire d’erreurs")
    })
    @PutMapping("/update/{userId}")
    public ResponseEntity<?> updateUserInfo(
            @PathVariable UUID userId,
            @RequestBody UpdateUserInfoRequest request) {
        try {
            log.info("Received request to update user with ID: {}", userId);
            log.info("Update details: Username={}, Email={}, RoleId={}", request.getUsername(), request.getEmail(), request.getRoleId());

            userService.updateUserInfo(Objects.requireNonNull(userId, "userId"), request);
            return ResponseEntity.ok().body("User updated successfully.");
        } catch (Exception e) {
            log.error("Error updating user: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Error updating user: " + e.getMessage());
        }
    }
}
