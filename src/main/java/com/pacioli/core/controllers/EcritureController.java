package com.pacioli.core.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.media.Content;


import com.pacioli.core.DTO.EcritureDTO;
import com.pacioli.core.DTO.EcritureExportDTO;
import com.pacioli.core.DTO.EcritureFilter;
import com.pacioli.core.enums.EcritureStatus;
import com.pacioli.core.DTO.LineDTO;
import com.pacioli.core.models.Ecriture;
import com.pacioli.core.models.Journal;
import com.pacioli.core.models.Line;
import com.pacioli.core.models.Account;
import com.pacioli.core.repositories.UserRepository;
import com.pacioli.core.services.DossierService;
import com.pacioli.core.services.EcritureService;
import com.pacioli.core.services.ExerciseService;
import com.pacioli.core.services.JournalService;
import com.pacioli.core.utils.SecurityHelper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityNotFoundException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Tag(name = "Écritures", description = "Saisie comptable, filtres, export et parcours de validation.")
@RestController
@RequestMapping("/api/ecritures")
public class EcritureController {
    @Autowired
    private EcritureService ecritureService;
    @Autowired
    private ExerciseService exerciseService;
    @Autowired
    private JournalService journalService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private DossierService dossierService;
    @Autowired
    private SecurityHelper securityHelper;
    @Autowired
    private ObjectMapper objectMapper;

    @Operation(operationId = "ecriture_getEcrituresWithExercisesByExerciseAndCabinet_get_filter", summary = "Filtrer et paginer les écritures",
            description = "cabinetId et dossierId sont obligatoires. Les filtres se combinent avec ET ; compte, libellé, débit et crédit doivent correspondre à la même ligne. Les recherches textuelles sont partielles et insensibles à la casse ; % et _ sont littéraux. Avec des filtres de lignes, seules les lignes correspondantes sont retournées. Pagination par écriture, tri par date puis ID croissants. status permet de limiter à VERIFIED ou UNVERIFIED.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "400", description = "Paramètre ou contenu invalide"),
        @ApiResponse(responseCode = "403", description = "Accès refusé ou compte indisponible")
    })
    @GetMapping("/filter")
    public ResponseEntity<Page<EcritureDTO>> getEcrituresWithExercisesByExerciseAndCabinet(
            @RequestParam(value = "exerciseId", required = false) Long exerciseId,
            @RequestParam("cabinetId") Long cabinetId,
            @RequestParam("dossierId") Long dossierId,
            @RequestParam(value = "startDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(value = "endDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(value = "journal", required = false) String journal,
            @RequestParam(value = "account", required = false) String account,
            @RequestParam(value = "label", required = false) String label,
            @RequestParam(value = "debit", required = false) Double debit,
            @RequestParam(value = "credit", required = false) Double credit,
            @RequestParam(value = "status", required = false) EcritureStatus status,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "20") int size,
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {

        log.info("User {} filtering ecritures for dossier: {}, cabinet: {}",
                principal.getUsername(), dossierId, cabinetId);

        UUID userId = Objects.requireNonNull(extractUserIdFromPrincipal(principal), "userId");
        Long did = Objects.requireNonNull(dossierId, "dossierId");
        Long cid = Objects.requireNonNull(cabinetId, "cabinetId");

        // ✅ SECURITY CHECK: Verify PACIOLI or user has access to this dossier
        boolean hasAccess = securityHelper.isPacioli(principal)
                || dossierService.userHasAccessToDossier(userId, did);

        if (!hasAccess) {
            log.error("User {} attempted to access ecritures from unauthorized dossier {}",
                    principal.getUsername(), did);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        if (exerciseId != null) {
            boolean isValid = exerciseService.validateExerciseAndCabinet(exerciseId, cid);
            if (!isValid) {
                return ResponseEntity.badRequest().body(null);
            }
        }

        Page<EcritureDTO> ecritures;
        ecritures = ecritureService.filterEcritures(exerciseId, cid, did,
                new EcritureFilter(startDate, endDate, journal, account, label, debit, credit, status), page, size);
        return ResponseEntity.ok(ecritures);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<String> handleInvalidFilterParameter(MethodArgumentTypeMismatchException ex) {
        return ResponseEntity.badRequest().body("Invalid value for parameter '" + ex.getName() + "'");
    }

    // Fetch Ecritures by Piece ID
    @Operation(operationId = "ecriture_getEcrituresByPieceId_get_piece_pieceId", summary = "Lister les écritures d’une pièce",
            description = "Retourne les écritures et leurs lignes associées à la pièce demandée.")
    @GetMapping("/piece/{pieceId}")
    public ResponseEntity<List<Ecriture>> getEcrituresByPieceId(@PathVariable("pieceId") Long pieceId) {
        List<Ecriture> ecritures = ecritureService.getEcrituresByPieceId(
                Objects.requireNonNull(pieceId, "pieceId"));
        return ResponseEntity.ok(ecritures);
    }

    @Operation(operationId = "ecriture_updateEcriture_put_id", summary = "Modifier une écriture",
            description = "Champs acceptés : journal (nom dans le dossier), entryDate (yyyy-MM-dd), line (tableau de lignes). Les autres clés sont ignorées. La modification remet le statut à UNVERIFIED.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "404", description = "Ressource introuvable"),
        @ApiResponse(responseCode = "500", description = "Erreur interne ; le corps dépend du gestionnaire d’erreurs")
    })
    @PutMapping("/{id}")
    public ResponseEntity<?> updateEcriture(@PathVariable Long id, @RequestBody Map<String, Object> updates) {
        try {
            // Fetch the existing Ecriture
            Ecriture existingEcriture = ecritureService.getEcritureById(Objects.requireNonNull(id, "id"));
            if (existingEcriture == null) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Ecriture non trouvée avec ID: " + id);
            }

            // Update only the provided fields
            updates.forEach((key, value) -> {
                switch (key) {
                    case "journal":
                        Long dossierIdForJournal = Objects.requireNonNull(
                                Objects.requireNonNull(existingEcriture.getPiece(), "piece").getDossier(), "dossier")
                                .getId();
                        Journal journal = journalService.findByName((String) value,
                                Objects.requireNonNull(dossierIdForJournal, "dossierId"));
                        if (journal == null) {
                            throw new RuntimeException("Journal non trouvé avec le nom: " + value);
                        }
                        existingEcriture.setJournal(journal);
                        break;
                    case "line":
                        existingEcriture.setLines(
                                objectMapper.convertValue(value, new TypeReference<List<Line>>() {}));
                        break;
                    case "entryDate":
                        existingEcriture.setEntryDate(LocalDate.parse((String) value));
                        break;
                    default:
                        // Ignore fields that are not part of the Ecriture entity
                        System.out.println("Ignorer un champ invalide: " + key);
                }
            });

            // Save the updated Ecriture
            Ecriture updatedEcriture = ecritureService.updateEcriture(existingEcriture);
            return ResponseEntity.ok(updatedEcriture);

        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Une erreur s'est produite: " + e.getMessage());
        }
    }

    @Operation(operationId = "ecriture_deleteEcritures_delete_delete", summary = "Supprimer plusieurs écritures",
            description = "Le corps JSON est un tableau d’identifiants d’écritures. Retourne un message de confirmation.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "404", description = "Ressource introuvable"),
        @ApiResponse(responseCode = "500", description = "Erreur interne ; le corps dépend du gestionnaire d’erreurs")
    })
    @DeleteMapping("/delete")
    public ResponseEntity<String> deleteEcritures(@RequestBody List<Long> ecritureIds) {
        try {
            ecritureService.deleteEcritures(Objects.requireNonNull(ecritureIds, "ecritureIds"));
            return ResponseEntity.ok("Ecritures deleted successfully");
        } catch (EntityNotFoundException ex) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Ecriture non trouvée avec ID: " + ecritureIds);
        } catch (Exception ex) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Une erreur s'est produite: " + ex.getMessage());
        }
    }

    @Operation(operationId = "ecriture_updateCompte_put_update_compte", summary = "Changer le compte de plusieurs lignes",
            description = "Le paramètre account est l’ID du compte, sous forme de chaîne. Le tableau JSON contient des IDs de LIGNES, malgré le nom interne ecritureIds. Les écritures parentes repassent à UNVERIFIED.")
    @PutMapping("/update-compte")
    public ResponseEntity<String> updateCompte(
            @RequestParam("account") String account,
            @RequestBody List<Long> ecritureIds) {
        ecritureService.updateCompte(account, Objects.requireNonNull(ecritureIds, "ecritureIds"));
        return ResponseEntity.ok("Compte updated successfully");
    }

    @Operation(operationId = "ecriture_getEcritureDetails_get_ecritures_ecritureId", summary = "Consulter une écriture et sa navigation",
            description = "Retourne les lignes, le journal, la pièce et le dossier, ainsi que status, nextEcritureId et isLast. Le prochain ID est une autre écriture UNVERIFIED du même dossier : ID supérieur le plus petit, sinon retour au premier ID inférieur. Tous les exercices et journaux du dossier sont concernés, indépendamment des filtres de liste. Utiliser uniquement nextEcritureId renvoyé par le serveur et recharger le détail à chaque navigation ; un autre utilisateur peut avoir validé la cible entre-temps. Consulter une écriture ne la valide pas. isLast signifie qu’il ne reste aucune AUTRE écriture non validée ; il peut être true avant de valider l’écriture courante. Aucun ID précédent n’est fourni.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "400", description = "Paramètre ou contenu invalide"),
        @ApiResponse(responseCode = "401", description = "Authentification ou identifiants invalides"),
        @ApiResponse(responseCode = "403", description = "Accès refusé ou compte indisponible"),
        @ApiResponse(responseCode = "404", description = "Ressource introuvable")
    })
    @GetMapping("/ecritures/{ecritureId}")
    public ResponseEntity<EcritureDTO> getEcritureDetails(@PathVariable Long ecritureId) {
        EcritureDTO ecritureDetails = ecritureService.getEcritureDetails(
                Objects.requireNonNull(ecritureId, "ecritureId"));
        return ResponseEntity.ok(ecritureDetails);
    }

    @Operation(operationId = "ecriture_verifyEcriture_patch_ecritures_ecritureId_verify", summary = "Marquer une écriture comme validée",
            description = "Sans corps de requête. Opération idempotente avec contrôle d’accès au dossier, sauf accès administrateur PACIOLI. Retourne le détail et la navigation actualisés. Si tout est validé : nextEcritureId=null et isLast=true. Les montants et le statut de la pièce ne changent pas.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "400", description = "Paramètre ou contenu invalide"),
        @ApiResponse(responseCode = "401", description = "Authentification ou identifiants invalides"),
        @ApiResponse(responseCode = "403", description = "Accès refusé ou compte indisponible"),
        @ApiResponse(responseCode = "404", description = "Ressource introuvable")
    })
    @PatchMapping("/ecritures/{ecritureId}/verify")
    public ResponseEntity<EcritureDTO> verifyEcriture(@PathVariable Long ecritureId) {
        return ResponseEntity.ok(ecritureService.verifyEcriture(ecritureId));
    }

    @Operation(operationId = "ecriture_unverifyEcriture_patch_ecritures_ecritureId_unverify", summary = "Annuler la validation d’une écriture",
            description = "Sans corps de requête. Opération idempotente : remet le statut à UNVERIFIED et retourne le détail avec la navigation actualisée. Les montants, lignes et statut de pièce restent inchangés. Requiert l’accès au dossier ou le rôle PACIOLI.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "400", description = "Paramètre ou contenu invalide"),
        @ApiResponse(responseCode = "401", description = "Authentification ou identifiants invalides"),
        @ApiResponse(responseCode = "403", description = "Accès refusé ou compte indisponible"),
        @ApiResponse(responseCode = "404", description = "Ressource introuvable")
    })
    @PatchMapping("/ecritures/{ecritureId}/unverify")
    public ResponseEntity<EcritureDTO> unverifyEcriture(@PathVariable Long ecritureId) {
        return ResponseEntity.ok(ecritureService.unverifyEcriture(ecritureId));
    }

    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    public ResponseEntity<Void> handleDossierAccessDenied() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
    }

    @ExceptionHandler(org.springframework.security.authentication.AuthenticationCredentialsNotFoundException.class)
    public ResponseEntity<Void> handleAuthenticationRequired() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
    }

    @Operation(operationId = "ecriture_updateEcriture_put_lines_ecritureId", summary = "Modifier une écriture et ses lignes",
            description = "Reçoit un EcritureDTO avec entryDate, journal.id et les lignes. La date et le journal sont obligatoires ; les débits et crédits doivent être équilibrés selon la précision du dossier. Les données de conversion sont prises en charge. Une modification remet le statut à UNVERIFIED. Les champs status, nextEcritureId et isLast sont en lecture seule.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "400", description = "Paramètre ou contenu invalide"),
        @ApiResponse(responseCode = "500", description = "Erreur interne ; le corps dépend du gestionnaire d’erreurs")
    })
    @PutMapping("/lines/{ecritureId}")
    public ResponseEntity<String> updateEcriture(
            @PathVariable Long ecritureId,
            @RequestBody EcritureDTO ecritureRequest) {
        try {
            // log.debug("Received exchange rate update request for ecriture {}: {}",
            // ecritureId, ecritureRequest);

            // Log exchange rate information if present
            if (ecritureRequest.getExchangeRate() != null) {
                log.debug("Exchange rate information provided: rate={}, from={}, to={}, date={}",
                        ecritureRequest.getExchangeRate(),
                        ecritureRequest.getOriginalCurrency(),
                        ecritureRequest.getConvertedCurrency(),
                        ecritureRequest.getExchangeRateDate());
            }
            // Log the amountUpdated field if present
            if (ecritureRequest.getAmountUpdated() != null) {
                log.debug("Amount updated flag provided: {}", ecritureRequest.getAmountUpdated());
            }

            Ecriture updateRequest = mapUpdateRequest(ecritureRequest);
            ecritureService.updateEcriture(Objects.requireNonNull(ecritureId, "ecritureId"),
                    updateRequest);

            return ResponseEntity.ok("L'écriture a été mise à jour avec succès.");
        } catch (IllegalArgumentException ex) {
            log.error("Validation error during update: {}", ex.getMessage(), ex);
            return ResponseEntity.badRequest().body(ex.getMessage());
        } catch (Exception ex) {
            log.error("Unexpected error during update", ex);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Erreur interne du serveur.");
        }
    }

    private Ecriture mapUpdateRequest(EcritureDTO request) {
        Ecriture ecriture = new Ecriture();
        ecriture.setEntryDate(request.getEntryDate());
        ecriture.setExchangeRate(request.getExchangeRate());
        ecriture.setOriginalCurrency(request.getOriginalCurrency());
        ecriture.setConvertedCurrency(request.getConvertedCurrency());
        ecriture.setExchangeRateDate(request.getExchangeRateDate());
        ecriture.setAmountUpdated(request.getAmountUpdated());
        ecriture.setManuallyUpdated(request.getManuallyUpdated());
        ecriture.setManualUpdateDate(request.getManualUpdateDate());

        if (request.getJournal() != null) {
            Journal journal = new Journal();
            journal.setId(request.getJournal().getId());
            journal.setName(request.getJournal().getName());
            journal.setType(request.getJournal().getType());
            ecriture.setJournal(journal);
        }

        if (request.getLines() != null) {
            ecriture.setLines(request.getLines().stream()
                    .map(this::mapUpdateLine)
                    .toList());
        }

        return ecriture;
    }

    private Line mapUpdateLine(LineDTO request) {
        Line line = new Line();
        line.setId(request.getId());
        line.setLabel(request.getLabel());
        line.setDebit(request.getDebit());
        line.setCredit(request.getCredit());
        line.setTaxRate(request.getTaxRate());
        line.setManuallyUpdated(request.getManuallyUpdated());
        line.setManualUpdateDate(request.getManualUpdateDate());
        line.setOriginalDebit(request.getOriginalDebit());
        line.setOriginalCredit(request.getOriginalCredit());
        line.setOriginalCurrency(request.getOriginalCurrency());
        line.setExchangeRate(request.getExchangeRate());
        line.setConvertedCurrency(request.getConvertedCurrency());
        line.setExchangeRateDate(request.getExchangeRateDate() != null ? request.getExchangeRateDate().toString() : null);
        line.setUsdDebit(request.getUsdDebit());
        line.setUsdCredit(request.getUsdCredit());
        line.setConvertedDebit(request.getConvertedDebit());
        line.setConvertedCredit(request.getConvertedCredit());

        if (request.getAccount() != null) {
            Account account = new Account();
            account.setId(request.getAccount().getId());
            line.setAccount(account);
        }

        return line;
    }

    @Operation(operationId = "ecriture_exportEcritures_get_export", summary = "Exporter les écritures filtrées en JSON",
            description = "Retourne un tableau EcritureExportDTO, pas un fichier Excel. Filtrage par dossier, exercice, journal, dates et statut. status=VERIFIED sélectionne les écritures validées, status=UNVERIFIED les non validées ; omettre status pour toutes les écritures. endDate vaut la date du jour si omise. Requiert l’accès au dossier.")
    @GetMapping("/export")
    public List<EcritureExportDTO> exportEcritures(
            @RequestParam("dossierId") Long dossierId,
            @RequestParam(value = "exerciseId", required = false) Long exerciseId,
            @RequestParam(value = "journalId", required = false) Long journalId,
            @RequestParam(value = "startDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(value = "endDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(value = "status", required = false) EcritureStatus status,
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {

        log.info("User {} exporting ecritures for dossier: {}", principal.getUsername(), dossierId);

        UUID userId = Objects.requireNonNull(extractUserIdFromPrincipal(principal), "userId");
        Long did = Objects.requireNonNull(dossierId, "dossierId");

        // ✅ SECURITY CHECK: Verify PACIOLI or user has access to this dossier
        boolean hasAccess = securityHelper.isPacioli(principal)
                || dossierService.userHasAccessToDossier(userId, did);

        if (!hasAccess) {
            log.error("User {} attempted to export ecritures from unauthorized dossier {}",
                    principal.getUsername(), did);
            throw new SecurityException("This dossier " + did + " does not exist in your cabinet");
        }

        // Default `endDate` to `LocalDate.now()` if missing
        endDate = (endDate != null) ? endDate : LocalDate.now();

        List<EcritureExportDTO> exportData;
        exportData = ecritureService.exportEcritures(
                did, exerciseId, journalId, startDate, endDate, status);

        return exportData;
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
