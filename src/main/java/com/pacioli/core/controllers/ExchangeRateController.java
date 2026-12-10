package com.pacioli.core.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.media.Content;


import com.pacioli.core.models.ExchangeRate;
import com.pacioli.core.repositories.ExchangeRateRepository;
import com.pacioli.core.services.ExchangeRateService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@Tag(name = "Taux de change", description = "Consultation et alimentation des taux de change par date.")
@RestController
@RequestMapping("/api/exchange-rates")
public class ExchangeRateController {

    @Autowired
    private ExchangeRateService exchangeRateService;

    @Autowired
    private ExchangeRateRepository exchangeRateRepository;

    @Operation(operationId = "exchangeRate_getExchangeRates_get", summary = "Consulter les taux de change",
            description = "date filtre les taux d’un jour au format yyyy-MM-dd. Sans date, tous les taux enregistrés sont retournés.")
    @GetMapping
    public ResponseEntity<List<ExchangeRate>> getExchangeRates(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {

        if (date != null) {
            return ResponseEntity.ok(exchangeRateRepository.findByDate(date));
        } else {
            return ResponseEntity.ok(exchangeRateRepository.findAll());
        }
    }

    @Operation(operationId = "exchangeRate_initializeHistoricalData_post_initialize", summary = "Initialiser l’historique des taux",
            description = "Déclenche l’initialisation de l’historique des taux dans la base.")
    @PostMapping("/initialize")
    public ResponseEntity<String> initializeHistoricalData() {
        exchangeRateService.initializeHistoricalData();
        return ResponseEntity.ok("Historical data initialization triggered");
    }

    @Operation(operationId = "exchangeRate_fetchTodayRates_post_fetch_today", summary = "Récupérer et enregistrer les taux du jour",
            description = "Appelle le service de taux et enregistre les résultats avant de les retourner.")
    @PostMapping("/fetch-today")
    public ResponseEntity<List<ExchangeRate>> fetchTodayRates() {
        List<ExchangeRate> rates = exchangeRateService.fetchAndSaveLatestRates();
        return ResponseEntity.ok(rates);
    }

    @Operation(operationId = "exchangeRate_updateMissingDays_post_update_missing", summary = "Compléter les jours manquants",
            description = "Déclenche le complément des taux pour les dates absentes.")
    @PostMapping("/update-missing")
    public ResponseEntity<String> updateMissingDays() {
        exchangeRateService.updateMissingDays();
        return ResponseEntity.ok("Missing days update triggered");
    }

    @Operation(operationId = "exchangeRate_fetchSpecificDate_post_fetch_date", summary = "Obtenir les taux pour une date",
            description = "Retourne les taux déjà stockés. Pour aujourd’hui, récupère les taux s’ils manquent. Pour une date historique absente, retourne 402 avec un tableau vide, selon les limites du fournisseur.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "402", description = "Taux historique absent ; récupération indisponible avec le fournisseur actuel")
    })
    @PostMapping("/fetch-date")
    public ResponseEntity<List<ExchangeRate>> fetchSpecificDate(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {

        // Check if we already have data for this date
        List<ExchangeRate> existingRates = exchangeRateRepository.findByDate(date);
        if (!existingRates.isEmpty()) {
            return ResponseEntity.ok(existingRates);
        }

        // If date is today, fetch actual rates
        if (date.isEqual(LocalDate.now())) {
            return ResponseEntity.ok(exchangeRateService.fetchAndSaveLatestRates());
        }

        // For historical dates, we can't fetch real data with the free plan
        return ResponseEntity.status(HttpStatus.PAYMENT_REQUIRED)
                .body(List.of());
    }
}