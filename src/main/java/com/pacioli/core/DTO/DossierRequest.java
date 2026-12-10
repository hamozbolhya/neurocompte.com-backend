package com.pacioli.core.DTO;

import com.pacioli.core.models.Exercise;
import lombok.Data;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

@Data
@Schema(description = "Création d’un dossier et de ses exercices.")
public class DossierRequest {

    @Schema(description = "Coordonnées du dossier ; cabinet.id et pays.code sont requis.")
    private DossierDTO dossier;
    @Schema(description = "Exercices comptables à créer avec le dossier.")
    private List<Exercise> exercises = new ArrayList<>();
}
