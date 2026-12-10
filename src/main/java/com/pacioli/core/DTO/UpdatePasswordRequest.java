package com.pacioli.core.DTO;

import lombok.Data;
import io.swagger.v3.oas.annotations.media.Schema;

@Data
@Schema(description = "Changement de mot de passe. /auth/change-password utilise email et currentPassword ; /users/{userId}/password utilise newPassword.")
public class UpdatePasswordRequest {
    @Schema(description = "Adresse email du compte pour /auth/change-password.", example = "comptable@example.test")
    private String email;
    @Schema(description = "Mot de passe actuel à vérifier.", example = "ancien-exemple", format = "password", accessMode = Schema.AccessMode.WRITE_ONLY)
    private String currentPassword;
    @Schema(description = "Nouveau mot de passe.", example = "nouvel-exemple", format = "password", accessMode = Schema.AccessMode.WRITE_ONLY)
    private String newPassword;

    // Optionnel: ajouter des champs pour l'audit
    @Schema(description = "Champ optionnel d’audit.")
    private String ipAddress;
    @Schema(description = "Champ optionnel d’audit.")
    private String userAgent;
}

