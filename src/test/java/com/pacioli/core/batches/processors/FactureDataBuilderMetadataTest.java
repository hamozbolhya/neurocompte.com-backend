package com.pacioli.core.batches.processors;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pacioli.core.DTO.FactureDataDTO;
import com.pacioli.core.utils.NormalizeCurrencyCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FactureDataBuilderMetadataTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final FactureDataBuilder builder = new FactureDataBuilder();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(builder, "invoiceMetadataMapper", new InvoiceMetadataMapper());
        ReflectionTestUtils.setField(builder, "normalizeCurrencyCode", new NormalizeCurrencyCode());
    }

    @Test
    void metadataAmountsAreNotRecalculatedFromTaxRate() throws Exception {
        JsonNode entry = objectMapper.readTree("""
                {
                  "Date": "02/07/2026",
                  "FactureNum": "KVAKFNHU-0005",
                  "DebitAmt": "20.00",
                  "CreditAmt": "0",
                  "TVARate": "20%",
                  "Devise": "USD"
                }
                """);
        JsonNode metadata = objectMapper.readTree("""
                {
                  "TotalAmountIncludingTax": "100.00",
                  "TotalAmountExcludingTax": "90.00",
                  "TaxBreakdown": [
                    { "TVARate": "20%", "BaseAmount": "90.00", "TaxAmount": "5.00" }
                  ]
                }
                """);

        FactureDataDTO dto = builder.buildFactureData(entry, metadata);

        assertTrue(dto.getMetadataPresent());
        assertEquals(100.00, dto.getTotalTTC());
        assertEquals(90.00, dto.getTotalHT());
        assertEquals(5.00, dto.getTotalTVA());
        assertNotEquals(16.67, dto.getTotalTVA(), 0.01);
    }
}
