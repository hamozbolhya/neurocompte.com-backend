package com.pacioli.core.DTO;

import lombok.Data;
import io.swagger.v3.oas.annotations.media.Schema;

@Data
@Schema(description = "Changement du statut de traitement d’une pièce justificative.")
public class UpdatePieceStatusRequest {
    @Schema(description = "Valeur du statut de pièce : UPLOADED, PROCESSING, PROCESSED, REJECTED ou DUPLICATE.", example = "REJECTED", allowableValues = {"UPLOADED", "PROCESSING", "PROCESSED", "REJECTED", "DUPLICATE"})
    private String status;
    /** Optional; stored when status is REJECTED */
    @Schema(description = "Motif facultatif conservé lors du rejet de la pièce.", example = "Document illisible")
    private String motifOfRejection;
}
