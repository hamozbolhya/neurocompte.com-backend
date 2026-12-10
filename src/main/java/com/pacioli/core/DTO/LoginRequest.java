package com.pacioli.core.DTO;

import lombok.Data;
import io.swagger.v3.oas.annotations.media.Schema;

@Data
@Schema(description = "Identifiants de connexion. Seuls email et password sont utilisés par /auth/login.")
public class LoginRequest {

    @Schema(description = "Champ historique non utilisé pour la connexion.")
    private String username;
    @Schema(description = "Adresse email du compte.", example = "comptable@example.test")
    private String email;
    @Schema(description = "Mot de passe du compte.", example = "exemple-a-remplacer", format = "password", accessMode = Schema.AccessMode.WRITE_ONLY)
    private String password;

}
