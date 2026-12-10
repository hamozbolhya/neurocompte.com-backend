package com.pacioli.core.DTO;

import lombok.Data;
import io.swagger.v3.oas.annotations.media.Schema;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.pacioli.core.enums.EcritureStatus;

import java.time.LocalDate;
import java.util.List;

@Data
@Schema(description = "Écriture comptable détaillée. Les champs de navigation sont calculés uniquement pour le détail et la validation.")
public class EcritureDTO {
    @Schema(description = "Identifiant numérique de l’écriture.", example = "12821")
    private Long id;
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    @Schema(description = "État de validation, indépendant du statut de la pièce.", example = "UNVERIFIED", accessMode = Schema.AccessMode.READ_ONLY)
    private EcritureStatus status;
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    @Schema(description = "ID d’une autre écriture non validée du même dossier, avec retour aux IDs inférieurs si nécessaire. null si aucune.", example = "12822", accessMode = Schema.AccessMode.READ_ONLY, nullable = true)
    private Long nextEcritureId;
    @JsonProperty(value = "isLast", access = JsonProperty.Access.READ_ONLY)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(description = "true si aucune AUTRE écriture non validée ne reste. Peut être true avant la validation de l’écriture courante.", example = "false", accessMode = Schema.AccessMode.READ_ONLY)
    private Boolean isLast;
    @Schema(description = "Numéro comptable de l’écriture.", example = "AC-2026-0001")
    private String uniqueEntryNumber;
    @Schema(description = "Date comptable au format yyyy-MM-dd.", example = "2026-12-01")
    private LocalDate entryDate;
    @Schema(description = "Journal comptable ; journal.id est requis pour la modification des lignes.")
    private JournalDTO journal;
    @Schema(description = "Lignes comptables ; la modification complète exige un équilibre débit/crédit.")
    private List<LineDTO> lines;
    @Schema(description = "Pièce source et informations du dossier.")
    private PieceDTO piece; // Add this field
    @Schema(description = "Taux de conversion appliqué aux montants.", example = "10.5")
    private Double exchangeRate;
    @Schema(description = "Code de la devise d’origine.", example = "EUR")
    private String originalCurrency;
    @Schema(description = "Code de la devise convertie.", example = "MAD")
    private String convertedCurrency;
    @Schema(description = "Date du taux de conversion.", example = "2026-12-01")
    private LocalDate exchangeRateDate;
    @Schema(description = "Indique une modification des montants.", example = "false")
    private Boolean amountUpdated;
    @Schema(description = "Indicateur de modification manuelle, distinct du statut de validation.", example = "false")
    private Boolean manuallyUpdated;
    @Schema(description = "Date de la modification manuelle.", example = "2026-12-01")
    private LocalDate manualUpdateDate;
}
