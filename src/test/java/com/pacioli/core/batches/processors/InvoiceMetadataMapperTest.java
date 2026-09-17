package com.pacioli.core.batches.processors;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pacioli.core.DTO.FactureDataDTO;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InvoiceMetadataMapperTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final InvoiceMetadataMapper mapper = new InvoiceMetadataMapper();

    @Test
    void applyTakesAiAmountsAsIsWithoutRecalculatingVat() throws Exception {
        JsonNode metadata = objectMapper.readTree("""
                {
                  "CounterpartyName": "Anysphere, Inc.",
                  "CounterpartyRegistrationNumber": "87-4436547",
                  "DueDate": "02/07/2026",
                  "TotalAmountIncludingTax": "20.00",
                  "TotalAmountExcludingTax": "20.00",
                  "TaxBreakdown": [
                    { "TVARate": "0%", "BaseAmount": "20.00", "TaxAmount": "0" }
                  ]
                }
                """);

        FactureDataDTO dto = new FactureDataDTO();
        mapper.apply(metadata, dto);

        assertTrue(dto.getMetadataPresent());
        assertEquals("Anysphere, Inc.", dto.getTier());
        assertEquals("87-4436547", dto.getIce());
        assertEquals("02/07/2026", dto.getDueDate());
        assertEquals(20.00, dto.getTotalTTC());
        assertEquals(20.00, dto.getTotalHT());
        assertEquals(0.00, dto.getTotalTVA());
        assertEquals("0.00%", dto.getTaxRatesDisplay());
        assertEquals("20.00", dto.getTaxBasesDisplay());
        assertEquals("0", dto.getTaxAmountsDisplay());
        assertEquals(0.0, dto.getTaxRate());
    }

    @Test
    void applyJoinsMultiRateBreakdownInOrder() throws Exception {
        JsonNode metadata = objectMapper.readTree("""
                {
                  "TotalAmountIncludingTax": "322.00",
                  "TotalAmountExcludingTax": "275.47",
                  "TaxBreakdown": [
                    { "TVARate": "19%", "BaseAmount": "178,610", "TaxAmount": "33,936" },
                    { "TVARate": "13%", "BaseAmount": "96,860", "TaxAmount": "12,591" }
                  ]
                }
                """);

        FactureDataDTO dto = new FactureDataDTO();
        mapper.apply(metadata, dto);

        assertEquals("19.00% ; 13.00%", dto.getTaxRatesDisplay());
        assertEquals("178,610 ; 96,860", dto.getTaxBasesDisplay());
        assertEquals("33,936 ; 12,591", dto.getTaxAmountsDisplay());
        assertEquals(46.53, dto.getTotalTVA(), 0.001);
        assertEquals(19.0, dto.getTaxRate());
    }

    @Test
    void emptyMetadataFieldsStayEmpty() throws Exception {
        JsonNode metadata = objectMapper.readTree("""
                {
                  "CounterpartyName": "",
                  "CounterpartyRegistrationNumber": "",
                  "DueDate": "",
                  "TotalAmountIncludingTax": "",
                  "TotalAmountExcludingTax": "",
                  "TaxBreakdown": []
                }
                """);

        FactureDataDTO dto = new FactureDataDTO();
        mapper.apply(metadata, dto);

        assertTrue(dto.getMetadataPresent());
        assertNull(dto.getTier());
        assertNull(dto.getIce());
        assertNull(dto.getDueDate());
        assertNull(dto.getTotalTTC());
        assertNull(dto.getTotalHT());
        assertNull(dto.getTotalTVA());
        assertNull(dto.getTaxRatesDisplay());
    }

    @Test
    void missingMetadataIsIgnored() {
        FactureDataDTO dto = new FactureDataDTO();
        mapper.apply(null, dto);
        assertNull(dto.getMetadataPresent());
        assertNull(dto.getTotalTTC());
    }
}
