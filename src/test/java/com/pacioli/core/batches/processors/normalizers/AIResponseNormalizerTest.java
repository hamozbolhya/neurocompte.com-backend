package com.pacioli.core.batches.processors.normalizers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AIResponseNormalizerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final AIResponseNormalizer normalizer = new AIResponseNormalizer();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(normalizer, "objectMapper", objectMapper);
    }

    @Test
    void normalizeInvoiceResponseKeepsMetadataAndEcritures() throws Exception {
        JsonNode aiResponse = objectMapper.readTree("""
                {
                  "outputText": "{\\"Ecritures\\":[{\\"Date\\":\\"02/07/2026\\",\\"JournalCode\\":\\"ACH\\",\\"JournalLib\\":\\"Journal des achats\\",\\"FactureNum\\":\\"KVAKFNHU-0005\\",\\"CompteNum\\":\\"612630000\\",\\"CompteLib\\":\\"ACHAT PRESTATIONS DE SERV\\",\\"EcritLib\\":\\"Cursor Pro\\",\\"DebitAmt\\":\\"20.00\\",\\"CreditAmt\\":\\"0\\",\\"TVARate\\":\\"0%\\",\\"Devise\\":\\"USD\\"},{\\"Date\\":\\"02/07/2026\\",\\"JournalCode\\":\\"ACH\\",\\"JournalLib\\":\\"Journal des achats\\",\\"FactureNum\\":\\"KVAKFNHU-0005\\",\\"CompteNum\\":\\"441100000\\",\\"CompteLib\\":\\"CURSOR\\",\\"EcritLib\\":\\"Cursor Pro\\",\\"DebitAmt\\":\\"0\\",\\"CreditAmt\\":\\"20.00\\",\\"TVARate\\":\\"0%\\",\\"Devise\\":\\"USD\\"}],\\"Metadata\\":{\\"CounterpartyName\\":\\"Anysphere, Inc.\\",\\"CounterpartyRegistrationNumber\\":\\"87-4436547\\",\\"DueDate\\":\\"02/07/2026\\",\\"TotalAmountIncludingTax\\":\\"20.00\\",\\"TotalAmountExcludingTax\\":\\"20.00\\",\\"TaxBreakdown\\":[{\\"TVARate\\":\\"0%\\",\\"BaseAmount\\":\\"20.00\\",\\"TaxAmount\\":\\"0\\"}]}}",
                  "stopReason": "Unknown",
                  "tokenUsage": 10670
                }
                """);

        JsonNode normalized = normalizer.normalizeAIResponse(aiResponse, false);

        assertTrue(normalized.has("ecritures"));
        assertEquals(2, normalized.get("ecritures").size());
        assertTrue(normalized.has("Metadata"));
        assertEquals("Anysphere, Inc.", normalized.get("Metadata").get("CounterpartyName").asText());
        assertFalse(normalized.get("ecritures").get(0).has("Metadata"));
    }

    @Test
    void normalizeInvoiceResponseWithoutMetadataStillWorks() throws Exception {
        JsonNode aiResponse = objectMapper.readTree("""
                {
                  "outputText": "{\\"Ecritures\\":[{\\"Date\\":\\"02/07/2026\\",\\"JournalCode\\":\\"ACH\\",\\"JournalLib\\":\\"Journal des achats\\",\\"FactureNum\\":\\"F1\\",\\"CompteNum\\":\\"612630000\\",\\"CompteLib\\":\\"ACHAT\\",\\"EcritLib\\":\\"Test\\",\\"DebitAmt\\":\\"10.00\\",\\"CreditAmt\\":\\"0\\",\\"TVARate\\":\\"0%\\",\\"Devise\\":\\"MAD\\"}]}"
                }
                """);

        JsonNode normalized = normalizer.normalizeAIResponse(aiResponse, false);

        assertTrue(normalized.has("ecritures"));
        assertEquals(1, normalized.get("ecritures").size());
        assertFalse(normalized.has("Metadata"));
    }
}
