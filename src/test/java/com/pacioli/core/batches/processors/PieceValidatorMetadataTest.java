package com.pacioli.core.batches.processors;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertTrue;

class PieceValidatorMetadataTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final PieceValidator validator = new PieceValidator();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(validator, "objectMapper", objectMapper);
    }

    @Test
    void unknownMetadataFieldDoesNotFailInvoiceValidation() throws Exception {
        JsonNode normalized = objectMapper.readTree("""
                {
                  "ecritures": [
                    {
                      "Date": "02/07/2026",
                      "JournalCode": "ACH",
                      "JournalLib": "Journal des achats",
                      "FactureNum": "KVAKFNHU-0005",
                      "CompteNum": "612630000",
                      "CompteLib": "ACHAT PRESTATIONS DE SERV",
                      "EcritLib": "Cursor Pro",
                      "DebitAmt": "20.00",
                      "CreditAmt": "0",
                      "TVARate": "0%",
                      "Devise": "USD",
                      "UnexpectedField": "ignored"
                    }
                  ],
                  "Metadata": {
                    "CounterpartyName": "Anysphere, Inc.",
                    "FutureUnknown": true
                  }
                }
                """);

        assertTrue(validator.isValidAIResponse(normalized));
    }
}
