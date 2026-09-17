package com.pacioli.core.batches.processors;

import com.fasterxml.jackson.databind.JsonNode;
import com.pacioli.core.DTO.FactureDataDTO;
import com.pacioli.core.utils.MoneyCalculator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Maps optional invoice-level {@code Metadata} from the AI response onto FactureData.
 * Amounts are taken from the AI as-is (via {@link MoneyCalculator}); HT / TVA / TTC are never derived.
 */
@Slf4j
@Component
public class InvoiceMetadataMapper {

    private static final Pattern NUMBER_PATTERN = Pattern.compile("[-+]?\\d+(?:\\.\\d+)?");

    public boolean hasMetadata(JsonNode metadata) {
        return metadata != null && !metadata.isNull() && metadata.isObject();
    }

    public void apply(JsonNode metadata, FactureDataDTO target) {
        if (!hasMetadata(metadata) || target == null) {
            return;
        }

        target.setMetadataPresent(true);
        target.setTier(text(metadata, "CounterpartyName"));
        target.setIce(text(metadata, "CounterpartyRegistrationNumber"));
        target.setDueDate(text(metadata, "DueDate"));

        String ttcRaw = text(metadata, "TotalAmountIncludingTax");
        String htRaw = text(metadata, "TotalAmountExcludingTax");
        BigDecimal ttc = MoneyCalculator.parseAmount(ttcRaw);
        BigDecimal ht = MoneyCalculator.parseAmount(htRaw);

        if (ttc != null) {
            target.setTotalTTC(MoneyCalculator.toDouble(ttc));
        }
        if (ht != null) {
            target.setTotalHT(MoneyCalculator.toDouble(ht));
        }

        applyTaxBreakdown(metadata.get("TaxBreakdown"), target, ht, ttc);
    }

    private void applyTaxBreakdown(JsonNode breakdown, FactureDataDTO target, BigDecimal ht, BigDecimal ttc) {
        if (breakdown == null || !breakdown.isArray() || breakdown.size() == 0) {
            return;
        }

        List<String> rates = new ArrayList<>();
        List<String> bases = new ArrayList<>();
        List<String> taxAmounts = new ArrayList<>();
        List<BigDecimal> parsedTaxAmounts = new ArrayList<>();

        for (JsonNode item : breakdown) {
            if (item == null || item.isNull()) {
                rates.add("");
                bases.add("");
                taxAmounts.add("");
                continue;
            }

            String rateRaw = text(item, "TVARate");
            String baseRaw = text(item, "BaseAmount");
            String taxRaw = text(item, "TaxAmount");

            rates.add(formatRate(rateRaw));
            bases.add(displayAmount(baseRaw));
            taxAmounts.add(displayAmount(taxRaw));

            BigDecimal parsedTax = MoneyCalculator.parseAmount(taxRaw);
            if (parsedTax != null) {
                parsedTaxAmounts.add(parsedTax);
            }

            if (target.getTaxRate() == null) {
                target.setTaxRate(parseTaxRate(rateRaw));
            }
        }

        target.setTaxRatesDisplay(MoneyCalculator.join(rates));
        target.setTaxBasesDisplay(MoneyCalculator.join(bases));
        target.setTaxAmountsDisplay(MoneyCalculator.join(taxAmounts));

        BigDecimal totalTva = MoneyCalculator.sum(parsedTaxAmounts);
        if (totalTva != null) {
            target.setTotalTVA(MoneyCalculator.toDouble(totalTva));
        }

        logHtTvaTtcMismatch(ht, totalTva, ttc);
    }

    private void logHtTvaTtcMismatch(BigDecimal ht, BigDecimal tva, BigDecimal ttc) {
        if (ht == null || tva == null || ttc == null) {
            return;
        }
        BigDecimal htPlusTva = MoneyCalculator.add(ht, tva);
        if (!MoneyCalculator.amountsEqual(htPlusTva, ttc)) {
            log.warn("⚠️ Metadata HT + TVA ≠ TTC (HT={}, TVA={}, HT+TVA={}, TTC={}). Export continues.",
                    ht, tva, htPlusTva, ttc);
        }
    }

    private String formatRate(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        Double parsed = parseTaxRate(raw);
        if (parsed == null) {
            return raw.trim();
        }
        return String.format(Locale.US, "%.2f%%", parsed);
    }

    private String displayAmount(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        return raw.trim();
    }

    Double parseTaxRate(String rawValue) {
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

    private String text(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return null;
        }
        String value = node.get(field).asText();
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
