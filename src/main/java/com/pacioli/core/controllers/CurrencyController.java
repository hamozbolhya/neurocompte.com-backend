package com.pacioli.core.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.media.Content;


import com.pacioli.core.models.Currency;
import com.pacioli.core.services.CurrencyService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "Devises", description = "Référentiel des devises et de leur activation.")
@RestController
@RequestMapping("/api/currencies")
public class CurrencyController {

    @Autowired
    private CurrencyService currencyService;

    @Operation(operationId = "currency_getAllCurrencies_get", summary = "Lister les devises",
            description = "activeOnly=true limite aux devises actives ; false retourne toutes les devises.")
    @GetMapping
    public ResponseEntity<List<Currency>> getAllCurrencies(
            @RequestParam(required = false, defaultValue = "true") boolean activeOnly) {

        if (activeOnly) {
            return ResponseEntity.ok(currencyService.getActiveCurrencies());
        } else {
            return ResponseEntity.ok(currencyService.getAllCurrencies());
        }
    }

    @Operation(operationId = "currency_getCurrencyByCode_get_code", summary = "Consulter une devise",
            description = "Utilise son code, par exemple MAD ou EUR ; retourne 404 si elle est absente.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "404", description = "Ressource introuvable")
    })
    @GetMapping("/{code}")
    public ResponseEntity<Currency> getCurrencyByCode(@PathVariable String code) {
        return currencyService.getCurrencyByCode(code)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @Operation(operationId = "currency_createCurrency_post", summary = "Créer une devise",
            description = "Enregistre la devise à partir des attributs fournis.")
    @PostMapping
    public ResponseEntity<Currency> createCurrency(@RequestBody Currency currency) {
        return ResponseEntity.ok(currencyService.saveCurrency(currency));
    }

    @Operation(operationId = "currency_updateCurrency_put_code", summary = "Modifier une devise",
            description = "Met à jour la devise identifiée par son code et conserve son ID existant.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "404", description = "Ressource introuvable")
    })
    @PutMapping("/{code}")
    public ResponseEntity<Currency> updateCurrency(
            @PathVariable String code,
            @RequestBody Currency currency) {

        return currencyService.getCurrencyByCode(code)
                .map(existingCurrency -> {
                    currency.setId(existingCurrency.getId());
                    return ResponseEntity.ok(currencyService.saveCurrency(currency));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @Operation(operationId = "currency_initializeCurrencies_post_initialize", summary = "Initialiser le référentiel des devises",
            description = "Déclenche l’initialisation des devises ; cette opération modifie le référentiel.")
    @PostMapping("/initialize")
    public ResponseEntity<String> initializeCurrencies() {
        currencyService.initializeCurrencies();
        return ResponseEntity.ok("Currency initialization triggered");
    }
}