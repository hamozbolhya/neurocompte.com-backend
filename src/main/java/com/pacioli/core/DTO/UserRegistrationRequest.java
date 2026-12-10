package com.pacioli.core.DTO;

import lombok.Data;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Set;

@Data
@Schema(description = "Demande d’inscription. Les rôles ne sont pas affectés par cette route.")
public class UserRegistrationRequest {
    @Schema(description = "Nom utilisateur souhaité.", example = "comptable.demo")
    private String username;
    @Schema(description = "Adresse email.", example = "comptable@example.test")
    private String email;
    @Schema(description = "Mot de passe à définir.", example = "exemple-a-remplacer", format = "password", accessMode = Schema.AccessMode.WRITE_ONLY)
    private String password;
    @Schema(description = "Champ historique ; ignoré par le contrôleur d’inscription.")
    private Set<String> roles;
}
