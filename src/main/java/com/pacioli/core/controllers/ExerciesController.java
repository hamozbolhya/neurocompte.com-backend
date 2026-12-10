package com.pacioli.core.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.media.Content;


import com.pacioli.core.DTO.ExerciseRequest;
import com.pacioli.core.models.Exercise;
import com.pacioli.core.repositories.UserRepository;
import com.pacioli.core.services.DossierService;
import com.pacioli.core.services.ExerciseService;
import com.pacioli.core.utils.SecurityHelper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Tag(name = "Exercices", description = "Périodes comptables rattachées aux dossiers et cabinets.")
@RestController
@RequestMapping("/api/exercises")
public class ExerciesController {
    @Autowired
    private  ExerciseService exerciseService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private DossierService dossierService;
    @Autowired
    private SecurityHelper securityHelper;

    public ExerciesController(ExerciseService exerciseService) {
        this.exerciseService = exerciseService;
    }

    @Operation(operationId = "exercies_getExercisesByCabinetId_get_cabinet_cabinetId", summary = "Lister les exercices d’un cabinet",
            description = "Retourne les exercices associés au cabinet demandé.")
    @GetMapping("/cabinet/{cabinetId}")
    public ResponseEntity<List<Exercise>> getExercisesByCabinetId(@PathVariable Long cabinetId) {
        List<Exercise> exercises = exerciseService.getExercisesByCabinetId(
                Objects.requireNonNull(cabinetId, "cabinetId"));
        return ResponseEntity.ok(exercises);
    }


    @Operation(operationId = "exercies_getExercisesByDossier_get_exercice_by_dossier_dossierId", summary = "Lister les exercices d’un dossier",
            description = "Contrôle l’accès au dossier avant de retourner ses exercices.")
    @GetMapping("/exercice-by-dossier/{dossierId}")
    public ResponseEntity<List<Exercise>> getExercisesByDossier(@PathVariable Long dossierId,
                                                                @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {

        log.info("User {} fetching exercises for dossier: {}", principal.getUsername(), dossierId);

        UUID userId = Objects.requireNonNull(extractUserIdFromPrincipal(principal), "userId");
        Long did = Objects.requireNonNull(dossierId, "dossierId");

        // ✅ SECURITY CHECK: Verify PACIOLI or user has access to this dossier
        boolean hasAccess = securityHelper.isPacioli(principal)
                || dossierService.userHasAccessToDossier(userId, did);

        if (!hasAccess) {
            log.error("User {} attempted to access exercises from unauthorized dossier {}",
                    principal.getUsername(), did);
            throw new SecurityException("This dossier " + did + " does not exist in your cabinet");
        }

        List<Exercise> exercises = exerciseService.getExercisesByDossier(did);
        return ResponseEntity.ok(exercises);
    }

    @Operation(operationId = "exercies_createExercisesForDossier_post_dossier_dossierId", summary = "Créer plusieurs exercices dans un dossier",
            description = "Le corps est un tableau de périodes startDate/endDate au format yyyy-MM-dd avec un indicateur active.")
    @PostMapping("/dossier/{dossierId}")
    public ResponseEntity<List<Exercise>> createExercisesForDossier(
            @PathVariable Long dossierId,
            @RequestBody List<ExerciseRequest> exerciseRequests) {

        List<Exercise> createdExercises = exerciseService.createExercisesForDossier(
                Objects.requireNonNull(dossierId, "dossierId"),
                Objects.requireNonNull(exerciseRequests, "exerciseRequests"));
        return ResponseEntity.ok(createdExercises);
    }

    private UUID extractUserIdFromPrincipal(org.springframework.security.core.userdetails.User principal) {
        if (principal == null) {
            log.error("Principal is null - user not authenticated");
            throw new SecurityException("User not authenticated");
        }

        String username = principal.getUsername();
        log.debug("Extracting user ID for username: {}", username);

        try {
            // Look up the user by username to get the UUID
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
            // Re-throw security exceptions
            throw e;
        } catch (Exception e) {
            log.error("Error extracting user ID for username {}: {}", username, e.getMessage(), e);
            throw new SecurityException("Error extracting user information: " + e.getMessage());
        }
    }
}