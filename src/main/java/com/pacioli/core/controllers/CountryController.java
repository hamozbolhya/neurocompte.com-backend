package com.pacioli.core.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.media.Content;


import com.pacioli.core.models.Country;
import com.pacioli.core.services.CountryService;
import com.pacioli.core.services.CurrencyService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "Pays", description = "Référentiel des pays et de leurs devises.")
@RestController
@RequestMapping("/api/countries")
public class CountryController {

    @Autowired
    private CountryService countryService;

    @Autowired
    private CurrencyService currencyService;

    @Operation(operationId = "country_getAllCountries_get", summary = "Lister les pays",
            description = "activeOnly=true limite aux pays actifs ; false retourne tous les pays.")
    @GetMapping
    public ResponseEntity<List<Country>> getAllCountries(
            @RequestParam(required = false, defaultValue = "true") boolean activeOnly) {

        if (activeOnly) {
            return ResponseEntity.ok(countryService.getActiveCountries());
        } else {
            return ResponseEntity.ok(countryService.getAllCountries());
        }
    }

    @Operation(operationId = "country_getCountryByCode_get_code", summary = "Consulter un pays par son code",
            description = "Retourne le pays correspondant au code, par exemple MA, ou 404.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "404", description = "Ressource introuvable")
    })
    @GetMapping("/{code}")
    public ResponseEntity<Country> getCountryByCode(@PathVariable String code) {
        return countryService.getCountryByCode(code)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @Operation(operationId = "country_createCountry_post", summary = "Créer un pays",
            description = "Enregistre le pays et ses paramètres de devise fournis.")
    @PostMapping
    public ResponseEntity<Country> createCountry(@RequestBody Country country) {
        return ResponseEntity.ok(countryService.saveCountry(country));
    }

    @Operation(operationId = "country_updateCountry_put_code", summary = "Modifier un pays",
            description = "Met à jour le pays identifié par son code ; retourne 404 s’il est absent.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "404", description = "Ressource introuvable")
    })
    @PutMapping("/{code}")
    public ResponseEntity<Country> updateCountry(
            @PathVariable String code,
            @RequestBody Country country) {

        return countryService.getCountryByCode(code)
                .map(existingCountry -> {
                    country.setId(existingCountry.getId());
                    return ResponseEntity.ok(countryService.saveCountry(country));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @Operation(operationId = "country_getCountriesByCurrency_get_currency_currencyCode", summary = "Lister les pays utilisant une devise",
            description = "currencyCode est un code de devise, par exemple MAD ou EUR.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "404", description = "Ressource introuvable")
    })
    @GetMapping("/currency/{currencyCode}")
    public ResponseEntity<List<Country>> getCountriesByCurrency(@PathVariable String currencyCode) {
        return currencyService.getCurrencyByCode(currencyCode)
                .map(currency -> ResponseEntity.ok(countryService.getCountriesByCurrency(currency)))
                .orElse(ResponseEntity.notFound().build());
    }

    @Operation(operationId = "country_updateCountryCurrency_put_code_currency_currencyCode", summary = "Changer la devise d’un pays",
            description = "Le pays et la devise sont identifiés par leurs codes dans le chemin.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "404", description = "Ressource introuvable")
    })
    @PutMapping("/{code}/currency/{currencyCode}")
    public ResponseEntity<Country> updateCountryCurrency(
            @PathVariable String code,
            @PathVariable String currencyCode) {

        try {
            Country updatedCountry = countryService.updateCountryCurrency(code, currencyCode);
            return ResponseEntity.ok(updatedCountry);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @Operation(operationId = "country_initializeCountries_post_initialize", summary = "Initialiser le référentiel des pays",
            description = "Déclenche l’initialisation des pays ; cette opération modifie le référentiel.")
    @PostMapping("/initialize")
    public ResponseEntity<String> initializeCountries() {
        countryService.initializeCountries();
        return ResponseEntity.ok("Country initialization triggered");
    }
}