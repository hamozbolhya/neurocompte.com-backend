package com.pacioli.core.DTO;

import lombok.Data;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;

@Data
@Schema(description = "Période comptable d’un dossier.")
public class ExerciseRequest {
    @Schema(description = "Date de début de l’exercice.", example = "2026-01-01")
    private LocalDate startDate;
    @Schema(description = "Date de fin de l’exercice.", example = "2026-12-31")
    private LocalDate endDate;
    @Schema(description = "Indique si l’exercice est actif.", example = "true")
    private Boolean active;
}