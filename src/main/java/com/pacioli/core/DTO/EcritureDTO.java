package com.pacioli.core.DTO;

import lombok.Data;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.pacioli.core.enums.EcritureStatus;

import java.time.LocalDate;
import java.util.List;

@Data
public class EcritureDTO {
    private Long id;
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private EcritureStatus status;
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private Long nextEcritureId;
    @JsonProperty(value = "isLast", access = JsonProperty.Access.READ_ONLY)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Boolean isLast;
    private String uniqueEntryNumber;
    private LocalDate entryDate;
    private JournalDTO journal;
    private List<LineDTO> lines;
    private PieceDTO piece; // Add this field
    private Double exchangeRate;
    private String originalCurrency;
    private String convertedCurrency;
    private LocalDate exchangeRateDate;
    private Boolean amountUpdated;
    private Boolean manuallyUpdated;
    private LocalDate manualUpdateDate;
}
