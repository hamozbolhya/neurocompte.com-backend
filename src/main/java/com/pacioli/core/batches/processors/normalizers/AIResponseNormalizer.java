package com.pacioli.core.batches.processors.normalizers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class AIResponseNormalizer {

    @Autowired
    private ObjectMapper objectMapper;

    public JsonNode normalizeAIResponse(JsonNode aiResponse, boolean isBankStatement) {
        try {
            if (isBankStatement) {
                return normalizeBankResponse(aiResponse);
            } else {
                return normalizeInvoiceResponse(aiResponse);
            }
        } catch (Exception e) {
            log.error("❌ Error normalizing AI response: {}", e.getMessage());
            return aiResponse; // Return original if normalization fails
        }
    }

    private JsonNode normalizeBankResponse(JsonNode bankResponse) {
        try {
            // For bank responses, we need to extract from outputText
            if (bankResponse.has("outputText")) {
                String outputText = bankResponse.get("outputText").asText();

                // ✅ NEW: Clean markdown code fences if present
                outputText = cleanMarkdownCodeFences(outputText);

                JsonNode parsedOutput = objectMapper.readTree(outputText);
                JsonNode ecrituresNode = extractBankEcritures(parsedOutput);

                if (ecrituresNode != null && ecrituresNode.isArray() && ecrituresNode.size() > 0) {
                    ObjectNode normalizedResponse = objectMapper.createObjectNode();
                    normalizedResponse.set("ecritures", ecrituresNode);
                    normalizedResponse.put("isBankStatement", true);

                    log.info("🏦 Normalized bank response with {} entries", ecrituresNode.size());
                    return normalizedResponse;
                } else {
                    log.error("❌ Could not extract bank ecritures from outputText");
                }
            } else {
                log.error("❌ Bank response missing outputText field");
            }
        } catch (Exception e) {
            log.error("❌ Error normalizing bank response: {}", e.getMessage());
        }

        // Return original if normalization fails
        log.warn("⚠️ Returning original bank response due to normalization failure");
        return bankResponse;
    }

    private JsonNode normalizeInvoiceResponse(JsonNode invoiceResponse) {
        try {
            // For invoice responses, check if we have outputText or direct Ecritures
            if (invoiceResponse.has("outputText")) {
                // Case 1: Response has outputText field (wrapped response)
                String outputText = invoiceResponse.get("outputText").asText();

                // ✅ NEW: Clean markdown code fences if present
                outputText = cleanMarkdownCodeFences(outputText);

                JsonNode parsedOutput = objectMapper.readTree(outputText);

                ObjectNode normalized = objectMapper.createObjectNode();
                if (parsedOutput.has("ecritures")) {
                    normalized.set("ecritures", parsedOutput.get("ecritures"));
                } else if (parsedOutput.has("Ecritures")) {
                    normalized.set("ecritures", parsedOutput.get("Ecritures"));
                } else if (parsedOutput.isArray()) {
                    // Direct array of ecritures
                    normalized.set("ecritures", parsedOutput);
                } else {
                    // If no ecritures found in outputText, use the entire outputText as ecritures
                    normalized.set("ecritures", parsedOutput);
                }

                copyMetadata(parsedOutput, normalized);
                normalized.put("isBankStatement", false);
                log.info("📄 Normalized invoice response from outputText");
                return normalized;

            } else if (invoiceResponse.has("ecritures") || invoiceResponse.has("Ecritures")) {
                // Case 2: Response already has ecritures directly
                ObjectNode normalized = objectMapper.createObjectNode();
                if (invoiceResponse.has("ecritures")) {
                    normalized.set("ecritures", invoiceResponse.get("ecritures"));
                } else {
                    normalized.set("ecritures", invoiceResponse.get("Ecritures"));
                }
                copyMetadata(invoiceResponse, normalized);
                normalized.put("isBankStatement", false);
                log.info("📄 Normalized invoice response (direct ecritures)");
                return normalized;
            }

        } catch (Exception e) {
            log.error("❌ Error normalizing invoice response: {}", e.getMessage());
        }

        // If normalization fails, return original
        return invoiceResponse;
    }

    private void copyMetadata(JsonNode source, ObjectNode target) {
        if (source == null || target == null || source.isArray()) {
            return;
        }
        JsonNode metadata = source.get("Metadata");
        if (metadata == null) {
            metadata = source.get("metadata");
        }
        if (metadata != null && !metadata.isNull()) {
            target.set("Metadata", metadata);
        }
    }

    // Clean markdown code fences
    private String cleanMarkdownCodeFences(String text) {
        if (text == null) {
            return "";
        }

        // Remove ```json and ``` markers
        String cleaned = text.trim();

        // Remove leading ```json or ```
        if (cleaned.startsWith("```json")) {
            cleaned = cleaned.substring(7).trim();
        } else if (cleaned.startsWith("```")) {
            cleaned = cleaned.substring(3).trim();
        }

        // Remove trailing ```
        if (cleaned.endsWith("```")) {
            cleaned = cleaned.substring(0, cleaned.length() - 3).trim();
        }

        return cleaned;
    }

    private JsonNode extractBankEcritures(JsonNode parsedJson) {
        log.info("🏦 Extracting bank ecritures from parsed JSON - keys: {}", parsedJson.fieldNames());

        if (parsedJson.has("Ecritures")) {
            JsonNode ecrituresNode = parsedJson.get("Ecritures");
            log.info("🏦 Found Ecritures node with {} transaction groups", ecrituresNode.size());

            if (ecrituresNode.isArray()) {
                ArrayNode allEntries = objectMapper.createArrayNode();

                for (JsonNode transactionGroup : ecrituresNode) {
                    if (transactionGroup.has("entries") && transactionGroup.get("entries").isArray()) {
                        JsonNode entries = transactionGroup.get("entries");

                        // Create a new object for each transaction group
                        ObjectNode transactionEntry = objectMapper.createObjectNode();
                        transactionEntry.set("entries", entries);
                        transactionEntry.put("isTransactionGroup", true);

                        // If first entry has Date, use it for the group
                        if (entries.size() > 0 && entries.get(0).has("Date")) {
                            transactionEntry.put("Date", entries.get(0).get("Date").asText());
                        }

                        allEntries.add(transactionEntry);
                    }
                }

                if (allEntries.size() > 0) {
                    log.info("🏦 Created {} transaction groups", allEntries.size());
                    return allEntries;
                }
            }
        }

        log.error("❌ Could not extract bank ecritures from structure");
        return null;
    }
}