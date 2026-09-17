package com.pacioli.core.batches.processors;

import com.fasterxml.jackson.databind.JsonNode;
import com.pacioli.core.DTO.FactureDataDTO;
import com.pacioli.core.batches.DTO.BaseDTOBuilder;
import com.pacioli.core.utils.MoneyCalculator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Component
public class FactureDataBuilder extends BaseDTOBuilder {

    private static final Pattern NUMBER_PATTERN = Pattern.compile("[-+]?\\d+(?:\\.\\d+)?");
    private static final int RATE_SCALE = 10;
    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);

    @Autowired
    private InvoiceMetadataMapper invoiceMetadataMapper;

    public FactureDataDTO buildFactureData(JsonNode entry) {
        return buildFactureData(entry, null);
    }

    public FactureDataDTO buildFactureData(JsonNode entry, JsonNode metadata) {
        FactureDataDTO factureData = new FactureDataDTO();

        try {
            factureData.setInvoiceNumber(extractInvoiceNumber(entry));
            setInvoiceDate(factureData, entry);

            if (invoiceMetadataMapper.hasMetadata(metadata)) {
                invoiceMetadataMapper.apply(metadata, factureData);
            } else {
                Double extractedTvaRate = extractTVARate(entry);
                setTotalAmounts(factureData, entry, extractedTvaRate);
                factureData.setTaxRate(resolveTaxRate(extractedTvaRate, factureData));
            }

            setCurrencyInformation(factureData, entry);
            setConversionInformation(factureData, entry);

            log.info("✅ Built FactureData DTO: invoiceNumber={}, currency={}, metadata={}",
                    factureData.getInvoiceNumber(), factureData.getDevise(),
                    Boolean.TRUE.equals(factureData.getMetadataPresent()));

        } catch (Exception e) {
            log.error("❌ Error building FactureData: {}", e.getMessage());
            factureData.setInvoiceNumber("ERROR-" + System.currentTimeMillis());
            factureData.setDevise("USD");
        }

        return factureData;
    }

    private String extractInvoiceNumber(JsonNode entry) {
        // First try to get from FactureNum field
        String factureNum = extractStringSafely(entry, "FactureNum", "");
        if (!factureNum.isEmpty()) {
            log.info("📄 Normal invoice with FactureNum: {}", factureNum);
            return factureNum;
        }

        // For bank statements, try to extract from EcritLib
        String ecritLib = extractStringSafely(entry, "EcritLib", "");
        if (ecritLib.contains("Facture")) {
            String invoiceNum = extractInvoiceNumberFromEcritLib(ecritLib);
            log.info("🏦 Extracted invoice number from EcritLib: {}", invoiceNum);
            return invoiceNum;
        }

        // Generate default
        String defaultInvoice = "BANK-" + System.currentTimeMillis();
        log.info("🏦 Generated bank invoice number: {}", defaultInvoice);
        return defaultInvoice;
    }

    private String extractInvoiceNumberFromEcritLib(String ecritLib) {
        try {
            if (ecritLib.contains("Facture")) {
                String[] parts = ecritLib.split("Facture");
                if (parts.length > 1) {
                    String invoicePart = parts[1].trim();
                    String invoiceNum = invoicePart.replaceAll("[^a-zA-Z0-9]", " ").trim().split(" ")[0];
                    return invoiceNum.isEmpty() ? "BANK-" + System.currentTimeMillis() : invoiceNum;
                }
            }
        } catch (Exception e) {
            log.trace("Error extracting invoice number from EcritLib: {}", e.getMessage());
        }
        return "BANK-" + System.currentTimeMillis();
    }

    private void setInvoiceDate(FactureDataDTO factureData, JsonNode entry) {
        try {
            String dateStr = extractStringSafely(entry, "Date", null);
            if (dateStr != null) {
                LocalDate localDate = parseDate(dateStr);
                factureData.setInvoiceDate(java.sql.Date.valueOf(localDate));
                log.info("📅 Set invoice date: {}", factureData.getInvoiceDate());
            }
        } catch (Exception e) {
            log.error("Failed to set invoice date: {}", e.getMessage());
        }
    }

    private Double extractTVARate(JsonNode entry) {
        try {
            JsonNode tvaNode = entry.get("TVARate");
            if (tvaNode != null && !tvaNode.isNull()) {
                if (tvaNode.isNumber()) {
                    return normalizeTaxRate(tvaNode.asDouble());
                } else {
                    return parseTaxRate(tvaNode.asText());
                }
            }
        } catch (Exception e) {
            log.trace("Error processing TVA rate: {}", e.getMessage());
        }
        return null;
    }

    private Double parseTaxRate(String rawValue) {
        if (rawValue == null || rawValue.trim().isEmpty()) {
            return null;
        }

        String normalized = rawValue.trim()
                .replace(',', '.')
                .replace("%", "");
        Matcher matcher = NUMBER_PATTERN.matcher(normalized);
        if (!matcher.find()) {
            return null;
        }

        return normalizeTaxRate(Double.parseDouble(matcher.group()));
    }

    private Double normalizeTaxRate(Double value) {
        if (value == null) {
            return null;
        }

        double normalized = value;
        if (normalized > 0 && normalized <= 1) {
            normalized *= 100;
        }

        while (normalized > 100 && normalized / 100 <= 100) {
            normalized /= 100;
        }

        return normalized;
    }

    private void setTotalAmounts(FactureDataDTO factureData, JsonNode entry, Double tvaRate) {
        // Legacy path only: pieces without Metadata.
        if (entry.has("TotalTTC")) {
            factureData.setTotalTTC(parseDoubleSafely(entry, "TotalTTC"));
        } else {
            Double debit = parseDoubleSafely(entry, "DebitAmt");
            Double credit = parseDoubleSafely(entry, "CreditAmt");
            factureData.setTotalTTC(Math.max(debit, credit));
        }

        if (entry.has("TotalHT")) {
            factureData.setTotalHT(parseDoubleSafely(entry, "TotalHT"));
        }

        if (entry.has("TotalTVA")) {
            factureData.setTotalTVA(parseDoubleSafely(entry, "TotalTVA"));
        }

        if (factureData.getTotalTTC() != null && tvaRate != null) {
            BigDecimal totalTTC = MoneyCalculator.fromDouble(factureData.getTotalTTC());
            factureData.setTotalTVA(MoneyCalculator.toDouble(
                    MoneyCalculator.tvaFromTtc(totalTTC, MoneyCalculator.fromDouble(tvaRate))));
            factureData.setTotalHT(MoneyCalculator.toDouble(
                    MoneyCalculator.htFromTtc(totalTTC, MoneyCalculator.fromDouble(tvaRate))));
        } else if (factureData.getTotalHT() == null && factureData.getTotalTTC() != null && factureData.getTotalTVA() != null) {
            factureData.setTotalHT(MoneyCalculator.toDouble(MoneyCalculator.subtract(
                    MoneyCalculator.fromDouble(factureData.getTotalTTC()),
                    MoneyCalculator.fromDouble(factureData.getTotalTVA()))));
        }

        if (factureData.getTotalTTC() != null && factureData.getTotalHT() != null && factureData.getTotalTVA() == null) {
            factureData.setTotalTVA(MoneyCalculator.toDouble(MoneyCalculator.subtract(
                    MoneyCalculator.fromDouble(factureData.getTotalTTC()),
                    MoneyCalculator.fromDouble(factureData.getTotalHT()))));
        }
    }

    private Double resolveTaxRate(Double extractedRate, FactureDataDTO factureData) {
        Double computedRate = computeTaxRateFromAmounts(factureData);
        if (computedRate == null) {
            return extractedRate;
        }

        if (extractedRate == null ||
                (extractedRate == 0 && computedRate > 0) ||
                (extractedRate > 30 && computedRate <= 30) ||
                (Math.abs(extractedRate - computedRate) > 1 && computedRate <= 30)) {
            log.warn("⚠️ Corrected suspicious TVA rate from {} to {} using invoice totals",
                    extractedRate, computedRate);
            return computedRate;
        }

        return extractedRate;
    }

    private Double computeTaxRateFromAmounts(FactureDataDTO factureData) {
        if (factureData.getTotalTVA() != null && factureData.getTotalTTC() != null && factureData.getTotalTTC() != 0) {
            return normalizeTaxRate(MoneyCalculator.fromDouble(factureData.getTotalTVA())
                    .multiply(ONE_HUNDRED)
                    .divide(MoneyCalculator.fromDouble(factureData.getTotalTTC()), RATE_SCALE, RoundingMode.HALF_UP)
                    .doubleValue());
        }

        if (factureData.getTotalTTC() != null && factureData.getTotalHT() != null && factureData.getTotalTTC() != 0) {
            BigDecimal totalTTC = MoneyCalculator.fromDouble(factureData.getTotalTTC());
            BigDecimal totalHT = MoneyCalculator.fromDouble(factureData.getTotalHT());
            if (totalHT.compareTo(BigDecimal.ZERO) == 0) {
                return null;
            }
            return normalizeTaxRate(totalTTC
                    .multiply(ONE_HUNDRED)
                    .divide(totalHT, RATE_SCALE, RoundingMode.HALF_UP)
                    .subtract(ONE_HUNDRED)
                    .doubleValue());
        }

        return null;
    }

    private void setCurrencyInformation(FactureDataDTO factureData, JsonNode entry) {
        if (entry.has("Devise")) {
            String rawCurrency = entry.get("Devise").asText();
            String normalizedCurrency = normalizeCurrencyCode.normalizeCurrencyCode(rawCurrency);
            factureData.setDevise(normalizedCurrency);
            factureData.setOriginalCurrency(normalizedCurrency);
        }

        if (entry.has("OriginalDevise")) {
            String rawCurrency = entry.get("OriginalDevise").asText();
            factureData.setOriginalCurrency(normalizeCurrencyCode.normalizeCurrencyCode(rawCurrency));
        }

        if (entry.has("ConvertedDevise") || entry.has("Devise")) {
            String rawCurrency = entry.has("ConvertedDevise") ? entry.get("ConvertedDevise").asText() : entry.get("Devise").asText();
            factureData.setConvertedCurrency(normalizeCurrencyCode.normalizeCurrencyCode(rawCurrency));
        }
    }

    private void setConversionInformation(FactureDataDTO factureData, JsonNode entry) {
        if (entry.has("ExchangeRate")) {
            double rate = parseDoubleSafely(entry, "ExchangeRate");
            factureData.setExchangeRate(rate);

            if (factureData.getTotalTTC() != null) {
                factureData.setConvertedTotalTTC(MoneyCalculator.toDouble(MoneyCalculator.multiply(
                        MoneyCalculator.fromDouble(factureData.getTotalTTC()),
                        MoneyCalculator.fromDouble(rate))));
            }
            if (factureData.getTotalHT() != null) {
                factureData.setConvertedTotalHT(MoneyCalculator.toDouble(MoneyCalculator.multiply(
                        MoneyCalculator.fromDouble(factureData.getTotalHT()),
                        MoneyCalculator.fromDouble(rate))));
            }
            if (factureData.getTotalTVA() != null) {
                factureData.setConvertedTotalTVA(MoneyCalculator.toDouble(MoneyCalculator.multiply(
                        MoneyCalculator.fromDouble(factureData.getTotalTVA()),
                        MoneyCalculator.fromDouble(rate))));
            }
        }

        if (entry.has("ExchangeRateDate")) {
            try {
                factureData.setExchangeRateDate(LocalDate.parse(entry.get("ExchangeRateDate").asText()));
            } catch (Exception e) {
                log.trace("Error parsing exchange rate date: {}", e.getMessage());
            }
        }

        // Set USD equivalents
        if (entry.has("UsdTotalTTC")) {
            factureData.setUsdTotalTTC(parseDoubleSafely(entry, "UsdTotalTTC"));
        }
        if (entry.has("UsdTotalHT")) {
            factureData.setUsdTotalHT(parseDoubleSafely(entry, "UsdTotalHT"));
        }
        if (entry.has("UsdTotalTVA")) {
            factureData.setUsdTotalTVA(parseDoubleSafely(entry, "UsdTotalTVA"));
        }
    }
}
