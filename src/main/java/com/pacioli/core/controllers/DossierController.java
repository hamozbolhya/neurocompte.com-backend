package com.pacioli.core.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.media.Content;


import com.pacioli.core.DTO.DossierDTO;
import com.pacioli.core.DTO.DossierRequest;
import com.pacioli.core.DTO.PaysDTO;
import com.pacioli.core.Exceptions.CompanyAiException;
import com.pacioli.core.models.Cabinet;
import com.pacioli.core.models.Dossier;
import com.pacioli.core.models.Exercise;
import com.pacioli.core.repositories.CountryRepository;
import com.pacioli.core.repositories.UserRepository;
import com.pacioli.core.services.DossierService;
import com.pacioli.core.utils.SecurityHelper;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Tag(name = "Dossiers", description = "Entreprises clientes, exercices comptables et synchronisation avec le service IA.")
@RestController
@RequestMapping("/api/dossiers")
public class DossierController {

    private final DossierService dossierService;

    @Autowired
    private CountryRepository countryRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private SecurityHelper securityHelper;

    public DossierController(DossierService dossierService) {
        this.dossierService = dossierService;
    }

    @Validated
    @Operation(operationId = "dossier_createDossier_post", summary = "Créer un dossier avec ses exercices",
            description = "Le corps contient dossier et exercises. dossier.cabinet.id et dossier.pays.code sont requis. Contrôle l’accès au cabinet ; la création synchronise également la société avec le service IA.")
    @PostMapping
    public ResponseEntity<DossierDTO> createDossier(@Valid @RequestBody DossierRequest request,
                                                    @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {
        String requestId = UUID.randomUUID().toString();
        log.info("[{}] User {} creating new dossier. Request: {}", requestId, principal.getUsername(), request);

        try {
            // Validate request
            if (request.getDossier() == null || request.getDossier().getCabinet() == null || request.getDossier().getCabinet().getId() == null) {
                log.error("[{}] Validation failed: Cabinet ID must not be null", requestId);
                throw new IllegalArgumentException("Cabinet ID must not be null");
            }

            log.debug("[{}] Incoming Dossier: {}", requestId, request.getDossier());
            log.debug("[{}] Incoming Exercises: {}", requestId, request.getExercises());

            // ✅ SECURITY CHECK: Verify PACIOLI or user has access to cabinet
            UUID userId = Objects.requireNonNull(extractUserId(principal), "userId");
            Long cabinetId = Objects.requireNonNull(request.getDossier().getCabinet().getId(), "cabinetId");

            boolean hasAccess = securityHelper.isPacioli(principal)
                    || dossierService.userHasAccessToCabinet(userId, cabinetId);

            if (!hasAccess) {
                log.error("[{}] Access denied for user {} to cabinet {}", requestId, principal.getUsername(), cabinetId);
                throw new SecurityException("User cannot access this cabinet");
            }

            // Convert DTO to entity
            Dossier dossierEntity = convertToEntity(request.getDossier());

            // country validation here
            if (dossierEntity.getCountry() == null || dossierEntity.getCountry().getCode() == null || dossierEntity.getCountry().getCode().isBlank()) {
                log.error("[{}] Validation failed: Country is required", requestId);
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le pays est requis pour créer un dossier.");
            }

            // Create dossier
            Dossier createdDossier = dossierService.createDossierSecure(dossierEntity, request.getExercises(), userId);

            log.info("[{}] Dossier created successfully with ID: {}", requestId, createdDossier.getId());

            // Convert back to DTO for response
            return ResponseEntity.ok(convertToDTO(createdDossier));

        } catch (CompanyAiException e) {
            // Company AI service error - propagate to client with appropriate status code
            log.error("[{}] Company AI service error: {}", requestId, e.getMessage(), e);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Erreur lors de la création de la société dans le service AI: " + e.getMessage(), e);

        } catch (IllegalArgumentException e) {
            // Validation errors
            log.error("[{}] Validation error: {}", requestId, e.getMessage(), e);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage(), e);

        } catch (SecurityException e) {
            log.error("[{}] Security error: {}", requestId, e.getMessage(), e);
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Accès refusé: " + e.getMessage(), e);

        } catch (Exception e) {
            // All other errors
            log.error("[{}] Unexpected error creating dossier: {}", requestId, e.getMessage(), e);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Une erreur inattendue est survenue lors de la création du dossier: " + e.getMessage(), e);
        }
    }

    // Endpoint to get details of a dossier by ID
    @Operation(operationId = "dossier_getDossierById_get_dossierId", summary = "Consulter un dossier",
            description = "Retourne les détails d’un dossier accessible à l’utilisateur.")
    @GetMapping("/{dossierId}")
    public ResponseEntity<DossierDTO> getDossierById(@PathVariable Long dossierId,
                                                     @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {
        log.info("User {} fetching dossier by ID: {}", principal.getUsername(), dossierId);
        try {
            UUID userId = Objects.requireNonNull(extractUserId(principal), "userId");
            Long did = Objects.requireNonNull(dossierId, "dossierId");

            // ✅ SECURITY CHECK: Verify PACIOLI or user has access to dossier
            boolean hasAccess = securityHelper.isPacioli(principal)
                    || dossierService.userHasAccessToDossier(userId, did);

            if (!hasAccess) {
                log.error("Access denied for user {} to dossier {}", principal.getUsername(), did);
                throw new SecurityException("User cannot access this dossier");
            }

            // ✅ Si PACIOLI, on peut bypasser la vérification user/dossier
            DossierDTO dossier;
            if (securityHelper.isPacioli(principal)) {
                log.info("PACIOLI user bypassing user validation for dossier {}", did);
                dossier = dossierService.getDossierForPacioli(did);
            } else {
                dossier = dossierService.getDossierForUser(did, userId);
            }

            return ResponseEntity.ok(dossier);
        } catch (SecurityException e) {
            log.error("User {} attempted to access unauthorized dossier {}", principal.getUsername(), dossierId);
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Accès refusé: " + e.getMessage(), e);
        }
    }

    @Operation(operationId = "dossier_getDossiers_get", summary = "Paginer les dossiers de l’utilisateur",
            description = "Retourne une page de dossiers ; page commence à 0 et size vaut 5 par défaut.")
    @GetMapping
    public Page<Dossier> getDossiers(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "5") int size,
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {

        log.info("User {} fetching all accessible dossiers", principal.getUsername());
        UUID userId = Objects.requireNonNull(extractUserId(principal), "userId");

        // Sinon, retourner seulement les dossiers accessibles par l'utilisateur
        log.info("Regular user {} accessing only their accessible dossiers", principal.getUsername());
        return dossierService.getDossiersForUser(userId, PageRequest.of(page, size));
    }

    @Operation(operationId = "dossier_getDossiersByCabinetId_get_cabinet_cabinetId", summary = "Paginer les dossiers d’un cabinet",
            description = "Contrôle l’accès au cabinet. Retourne une page de DossierDTO.")
    @GetMapping("/cabinet/{cabinetId}")
    public Page<DossierDTO> getDossiersByCabinetId(
            @PathVariable Long cabinetId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "5") int size,
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {

        log.info("User {} fetching dossiers for cabinet: {}", principal.getUsername(), cabinetId);

        try {
            UUID userId = Objects.requireNonNull(extractUserId(principal), "userId");
            Long cid = Objects.requireNonNull(cabinetId, "cabinetId");

            // ✅ Utilisation du Helper : PACIOLI ou Accès Cabinet standard
            boolean hasAccess = securityHelper.isPacioli(principal)
                    || dossierService.userHasAccessToCabinet(userId, cid);

            if (!hasAccess) {
                log.error("Access denied for user {} to cabinet {}", principal.getUsername(), cid);
                throw new SecurityException("User cannot access this cabinet");
            }

            // ✅ Si PACIOLI, retourner tous les dossiers du cabinet
            return dossierService.getDossiersByCabinetId(cid, PageRequest.of(page, size));

        } catch (SecurityException e) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Accès refusé", e);
        }
    }

    @Operation(operationId = "dossier_updateExercises_put_dossierId_exercises", summary = "Mettre à jour les exercices d’un dossier",
            description = "Le corps est une liste non vide d’exercices. Contrôle l’accès au dossier et applique les validations des périodes comptables.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "400", description = "Paramètre ou contenu invalide"),
        @ApiResponse(responseCode = "403", description = "Accès refusé ou compte indisponible"),
        @ApiResponse(responseCode = "500", description = "Erreur interne ; le corps dépend du gestionnaire d’erreurs")
    })
    @PutMapping("/{dossierId}/exercises")
    public ResponseEntity<Object> updateExercises(
            @PathVariable Long dossierId,
            @Valid @RequestBody List<Exercise> updatedExercises,
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {

        log.info("User {} updating exercises for dossier ID: {}", principal.getUsername(), dossierId);

        try {
            UUID userId = Objects.requireNonNull(extractUserId(principal), "userId");
            Long did = Objects.requireNonNull(dossierId, "dossierId");

            // ✅ SECURITY CHECK: Verify PACIOLI or user has access to this dossier
            boolean hasAccess = securityHelper.isPacioli(principal)
                    || dossierService.userHasAccessToDossier(userId, did);

            if (!hasAccess) {
                log.error("User {} attempted to update unauthorized dossier {}", principal.getUsername(), did);
                throw new SecurityException("User cannot access this dossier");
            }

            if (updatedExercises == null || updatedExercises.isEmpty()) {
                throw new IllegalArgumentException("The exercise list cannot be empty.");
            }

            // ✅ Si PACIOLI, on peut bypasser certaines vérifications internes
            Dossier updatedDossier;
            updatedDossier = dossierService.updateExercises(did, updatedExercises);
            return ResponseEntity.ok(updatedDossier);
        } catch (SecurityException e) {
            log.error("Access denied for user {}: {}", principal.getUsername(), e.getMessage());
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(e.getMessage());
        } catch (IllegalArgumentException ex) {
            log.error("Validation failed: {}", ex.getMessage());
            return ResponseEntity.badRequest().body(ex.getMessage());
        } catch (Exception ex) {
            log.error("Unexpected error: {}", ex.getMessage(), ex);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ex.getMessage());
        }
    }

    @Operation(operationId = "dossier_deleteExercises_delete_dossierId_exercises", summary = "Supprimer des exercices du dossier",
            description = "Le corps est une liste non vide d’IDs d’exercices. Réponse 204 sans contenu après suppression.")
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "Opération effectuée, sans contenu", content = @Content),
        @ApiResponse(responseCode = "400", description = "Paramètre ou contenu invalide"),
        @ApiResponse(responseCode = "403", description = "Accès refusé ou compte indisponible"),
        @ApiResponse(responseCode = "500", description = "Erreur interne ; le corps dépend du gestionnaire d’erreurs")
    })
    @DeleteMapping("/{dossierId}/exercises")
    public ResponseEntity<?> deleteExercises(
            @PathVariable Long dossierId,
            @RequestBody List<Long> exerciseIds,
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {

        try {
            log.info("User {} deleting exercises from dossier ID: {}, Exercises: {}", principal.getUsername(), dossierId, exerciseIds);

            UUID userId = Objects.requireNonNull(extractUserId(principal), "userId");
            Long did = Objects.requireNonNull(dossierId, "dossierId");

            // ✅ SECURITY CHECK: Verify PACIOLI or user has access to this dossier
            boolean hasAccess = securityHelper.isPacioli(principal)
                    || dossierService.userHasAccessToDossier(userId, did);

            if (!hasAccess) {
                log.error("User {} attempted to delete from unauthorized dossier {}", principal.getUsername(), did);
                throw new SecurityException("User cannot access this dossier");
            }

            if (exerciseIds == null || exerciseIds.isEmpty()) {
                throw new IllegalArgumentException("Les identifiants des exercices ne peuvent pas être vides");
            }
            dossierService.deleteExercises(did, exerciseIds);
            return ResponseEntity.noContent().build();
        } catch (SecurityException e) {
            log.error("Access denied for user {}: {}", principal.getUsername(), e.getMessage());
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(e.getMessage());
        } catch (IllegalArgumentException ex) {
            log.error("Validation failed: {}", ex.getMessage());
            return ResponseEntity.badRequest().body(ex.getMessage());
        } catch (Exception ex) {
            log.error("Unexpected error during deletion: {}", ex.getMessage(), ex);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Une erreur inattendue est survenue : " + ex.getMessage());
        }
    }

    @Operation(operationId = "dossier_updateDossier_put_details_id", summary = "Modifier les coordonnées d’un dossier",
            description = "Met à jour le dossier identifié dans le chemin à partir du DossierDTO fourni, après contrôle d’accès.")
    @PutMapping("/details/{id}")
    public ResponseEntity<DossierDTO> updateDossier(
            @PathVariable Long id,
            @RequestBody DossierDTO dossierDetails,
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {

        log.info("User {} updating dossier with ID: {}", principal.getUsername(), id);

        try {
            UUID userId = Objects.requireNonNull(extractUserId(principal), "userId");
            Long dossierPk = Objects.requireNonNull(id, "id");

            // ✅ SECURITY CHECK: Verify PACIOLI or user has access to this dossier
            boolean hasAccess = securityHelper.isPacioli(principal)
                    || dossierService.userHasAccessToDossier(userId, dossierPk);

            if (!hasAccess) {
                log.error("User {} attempted to update unauthorized dossier {}", principal.getUsername(), dossierPk);
                throw new SecurityException("User cannot access this dossier");
            }

            // Convert DTO to entity for the update
            Dossier dossierEntity = convertToEntity(dossierDetails);
            dossierEntity.setId(dossierPk); // Ensure the ID is set for update

            // ✅ SECURE: Use secure update method
            DossierDTO updatedDossier = dossierService.updateDossierSecure(dossierPk, dossierEntity, userId);
            return ResponseEntity.ok(updatedDossier);
        } catch (SecurityException e) {
            log.error("Access denied for user {}: {}", principal.getUsername(), e.getMessage());
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Accès refusé: " + e.getMessage(), e);
        }
    }

    @Operation(operationId = "dossier_deleteDossier_delete_dossierId", summary = "Supprimer un dossier",
            description = "Supprime le dossier accessible et ses données associées selon les règles du service. Réponse 204 sans contenu.")
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "Opération effectuée, sans contenu", content = @Content),
        @ApiResponse(responseCode = "403", description = "Accès refusé ou compte indisponible"),
        @ApiResponse(responseCode = "404", description = "Ressource introuvable"),
        @ApiResponse(responseCode = "500", description = "Erreur interne ; le corps dépend du gestionnaire d’erreurs")
    })
    @DeleteMapping("/{dossierId}")
    public ResponseEntity<?> deleteDossier(
            @PathVariable Long dossierId,
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {

        String requestId = UUID.randomUUID().toString();
        log.info("[{}] User {} deleting dossier with ID: {}", requestId, principal.getUsername(), dossierId);

        try {
            UUID userId = Objects.requireNonNull(extractUserId(principal), "userId");
            Long did = Objects.requireNonNull(dossierId, "dossierId");

            // ✅ SECURITY CHECK: Verify PACIOLI or user has access to this dossier
            boolean hasAccess = securityHelper.isPacioli(principal)
                    || dossierService.userHasAccessToDossier(userId, did);

            if (!hasAccess) {
                log.error("[{}] User {} attempted to delete unauthorized dossier {}", requestId, principal.getUsername(), did);
                throw new SecurityException("User cannot access this dossier");
            }


            dossierService.deleteDossierSecure(did, userId);
            log.info("[{}] Dossier deleted successfully with ID: {}", requestId, did);
            return ResponseEntity.noContent().build();

        } catch (SecurityException e) {
            log.error("[{}] Access denied: {}", requestId, e.getMessage());
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(e.getMessage());
        } catch (RuntimeException ex) {
            log.error("[{}] Error deleting dossier: {}", requestId, ex.getMessage());
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ex.getMessage());
        } catch (Exception ex) {
            log.error("[{}] Unexpected error during dossier deletion: {}", requestId, ex.getMessage(), ex);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Une erreur inattendue est survenue lors de la suppression du dossier: " + ex.getMessage());
        }
    }

    @Operation(operationId = "dossier_updateActivity_put_dossierId_activity", summary = "Modifier l’activité du dossier",
            description = "Le corps est un objet JSON avec la clé activity. Retourne le dossier mis à jour.")
    @PutMapping("/{dossierId}/activity")
    public ResponseEntity<DossierDTO> updateActivity(
            @PathVariable Long dossierId,
            @RequestBody Map<String, String> request,
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {

        String requestId = UUID.randomUUID().toString();
        log.info("[{}] User {} updating activity for dossier ID: {}", requestId, principal.getUsername(), dossierId);

        try {
            UUID userId = Objects.requireNonNull(extractUserId(principal), "userId");
            Long did = Objects.requireNonNull(dossierId, "dossierId");

            // ✅ SECURITY CHECK: Verify PACIOLI or user has access to this dossier
            boolean hasAccess = securityHelper.isPacioli(principal)
                    || dossierService.userHasAccessToDossier(userId, did);

            if (!hasAccess) {
                log.error("[{}] User {} attempted to update unauthorized dossier {}", requestId, principal.getUsername(), did);
                throw new SecurityException("User cannot access this dossier");
            }

            String activity = request.get("activity");
            DossierDTO updatedDossier;
            updatedDossier = dossierService.updateActivity(did, activity);
            log.info("[{}] Activity updated successfully for dossier ID: {}", requestId, did);
            return ResponseEntity.ok(updatedDossier);

        } catch (SecurityException e) {
            log.error("[{}] Access denied: {}", requestId, e.getMessage());
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Accès refusé: " + e.getMessage(), e);
        } catch (RuntimeException ex) {
            log.error("[{}] Error updating activity: {}", requestId, ex.getMessage());
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, ex.getMessage());
        } catch (Exception ex) {
            log.error("[{}] Unexpected error: {}", requestId, ex.getMessage(), ex);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Une erreur inattendue est survenue: " + ex.getMessage());
        }
    }

    private UUID extractUserId(org.springframework.security.core.userdetails.User principal) {
        if (principal == null) {
            log.error("Principal is null - user not authenticated");
            throw new SecurityException("User not authenticated");
        }

        String username = principal.getUsername();
        log.debug("Extracting user ID for username: {}", username);

        try {
            // Look up the user by the actual logged-in username
            com.pacioli.core.models.User user = userRepository.findByUsername(username)
                    .orElseThrow(() -> {
                        log.error("User not found for username: {}", username);
                        return new SecurityException("User not found");
                    });

            if (user.getId() == null) {
                log.error("User ID is null for user: {}", username);
                throw new SecurityException("User ID not found");
            }

            log.debug("Successfully extracted user ID: {} for user: {}", user.getId(), username);
            return user.getId();

        } catch (SecurityException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error extracting user ID for username {}: {}", username, e.getMessage(), e);
            throw new SecurityException("Error extracting user information: " + e.getMessage());
        }
    }

    @Operation(operationId = "dossier_batchUpdateAiCompanies_post_batch_update_ai_companies", summary = "Synchroniser les dossiers avec le service IA",
            description = "Opération de maintenance en lot. Met à jour les sociétés IA associées aux dossiers et retourne le bilan de synchronisation.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "500", description = "Erreur interne ; le corps dépend du gestionnaire d’erreurs")
    })
    @PostMapping("/batch/update-ai-companies")
    public ResponseEntity<Map<String, Object>> batchUpdateAiCompanies(
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {

        String requestId = UUID.randomUUID().toString();
        log.info("[{}] User {} requesting batch update of all companies in AI",
                requestId, principal.getUsername());

        try {
            // ✅ SECURITY CHECK: Uniquement pour PACIOLI
            if (!securityHelper.isPacioli(principal)) {
                log.error("[{}] Access denied for user {} - batch update requires PACIOLI role",
                        requestId, principal.getUsername());
                throw new SecurityException("Batch update requires PACIOLI privileges");
            }

            // Vérifier si une opération similaire est déjà en cours (optionnel)
            // Vous pouvez implémenter un système de verrouillage si nécessaire

            log.info("[{}] Starting batch update of all companies in AI service", requestId);

            // Démarrer la mise à jour
            int updatedCount = dossierService.updateAllCompaniesInAi();

            Map<String, Object> response = new HashMap<>();
            response.put("requestId", requestId);
            response.put("message", "Batch update completed successfully");
            response.put("updatedCompaniesCount", updatedCount);
            response.put("timestamp", LocalDateTime.now().toString());

            log.info("[{}] Batch update completed. Updated {} companies",
                    requestId, updatedCount);

            return ResponseEntity.ok(response);

        } catch (SecurityException e) {
            log.error("[{}] Security error: {}", requestId, e.getMessage(), e);
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Accès refusé: " + e.getMessage(), e);

        } catch (Exception e) {
            log.error("[{}] Unexpected error during batch update: {}",
                    requestId, e.getMessage(), e);

            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("requestId", requestId);
            errorResponse.put("error", "Failed to complete batch update");
            errorResponse.put("message", e.getMessage());
            errorResponse.put("timestamp", LocalDateTime.now().toString());

            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(errorResponse);
        }
    }

    private Dossier convertToEntity(DossierDTO dto) {
        Dossier dossier = new Dossier();
        dossier.setName(dto.getName());
        dossier.setICE(dto.getICE());
        dossier.setAddress(dto.getAddress());
        dossier.setCity(dto.getCity());
        dossier.setPhone(dto.getPhone());
        dossier.setEmail(dto.getEmail());
        dossier.setActivity(dto.getActivity());
        // Set decimal precision with validation
        if (dto.getDecimalPrecision() != null) {
            // Validate range (0-10)
            int precision = Math.max(0, Math.min(10, dto.getDecimalPrecision()));
            dossier.setDecimalPrecision(precision);
            log.info("Setting decimal precision to: {}", precision);
        } else {
            dossier.setDecimalPrecision(2); // Default
            log.info("Using default decimal precision: 2");
        }

        // Set country relationship from pays object
        if (dto.getPays() != null && dto.getPays().getCode() != null) {
            // Find country by code
            countryRepository.findByCode(dto.getPays().getCode()).ifPresent(dossier::setCountry);
        }

        Cabinet cabinet = new Cabinet();
        cabinet.setId(dto.getCabinet().getId());
        dossier.setCabinet(cabinet);

        // Set exercises if they exist in the DTO
        if (dto.getExercises() != null) {
            dossier.setExercises(dto.getExercises());
        }

        return dossier;
    }

    private DossierDTO convertToDTO(Dossier entity) {
        DossierDTO dto = new DossierDTO();
        dto.setId(entity.getId());
        dto.setName(entity.getName());
        dto.setICE(entity.getICE());
        dto.setAddress(entity.getAddress());
        dto.setCity(entity.getCity());
        dto.setPhone(entity.getPhone());
        dto.setEmail(entity.getEmail());
        dto.setActivity(entity.getActivity());

        // Set decimal precision
        dto.setDecimalPrecision(entity.getDecimalPrecision());

        // Set pays object from country relationship including currency
        if (entity.getCountry() != null) {
            PaysDTO paysDTO = new PaysDTO();
            paysDTO.setCountry(entity.getCountry().getName());
            paysDTO.setCode(entity.getCountry().getCode());

            // Add currency information if available
            if (entity.getCountry().getCurrency() != null) {
                PaysDTO.CurrencyDTO currencyDTO = new PaysDTO.CurrencyDTO();
                currencyDTO.setCode(entity.getCountry().getCurrency().getCode());
                currencyDTO.setName(entity.getCountry().getCurrency().getName());
                paysDTO.setCurrency(currencyDTO);
            }

            dto.setPays(paysDTO);
        }

        DossierDTO.CabinetDTO cabinetDTO = new DossierDTO.CabinetDTO();
        cabinetDTO.setId(entity.getCabinet().getId());
        dto.setCabinet(cabinetDTO);

        // Convert exercises
        if (entity.getExercises() != null) {
            dto.setExercises(entity.getExercises());
        }

        return dto;
    }
}