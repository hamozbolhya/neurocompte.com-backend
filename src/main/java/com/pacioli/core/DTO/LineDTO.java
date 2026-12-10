package com.pacioli.core.DTO;

import lombok.Data;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;

@Data
@Schema(description = "Ligne d’écriture avec compte, montants et données de conversion.")
public class LineDTO {
    @Schema(description = "Identifiant d’une ligne existante ; omettre pour ajouter une nouvelle ligne.", example = "501")
    private Long id;
    @Schema(description = "Libellé de la ligne.", example = "Achat de fournitures")
    private String label;
    @Schema(description = "Montant au débit.", example = "100.0")
    private Double debit;
    @Schema(description = "Montant au crédit.", example = "0.0")
    private Double credit;
    @Schema(description = "Taux de taxe associé.", example = "20.0")
    private Double taxRate;

    @Schema(description = "Compte comptable ; fournir account.id lors de la modification.")
    private AccountDTO account; // Full account object instead of just the name

    @Schema(description = "Indicateur de modification manuelle.", example = "false")
    private Boolean manuallyUpdated;
    @Schema(description = "Date de modification manuelle.", example = "2026-12-01")
    private LocalDate manualUpdateDate;

    // Already existing fields for original values
    @Schema(description = "Débit dans la devise d’origine.", example = "10.0")
    private Double originalDebit;
    @Schema(description = "Crédit dans la devise d’origine.", example = "0.0")
    private Double originalCredit;
    @Schema(description = "Code de la devise d’origine.", example = "EUR")
    private String originalCurrency;
    @Schema(description = "Taux appliqué à la ligne.", example = "10.5")
    private Double exchangeRate;

    // New fields for additional tracking
    @Schema(description = "Code de la devise convertie.", example = "MAD")
    private String convertedCurrency;
    @Schema(description = "Date du taux de conversion.", example = "2026-12-01")
    private LocalDate exchangeRateDate;
    @Schema(description = "Débit converti en dollars US.", example = "10.8")
    private Double usdDebit;
    @Schema(description = "Crédit converti en dollars US.", example = "0.0")
    private Double usdCredit;

    // Added converted amount fields
    @Schema(description = "Débit après conversion.", example = "105.0")
    private Double convertedDebit;
    @Schema(description = "Crédit après conversion.", example = "0.0")
    private Double convertedCredit;
}
