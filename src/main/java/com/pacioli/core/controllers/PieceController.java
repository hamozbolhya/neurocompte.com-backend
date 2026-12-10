package com.pacioli.core.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.media.Content;


import com.pacioli.core.DTO.*;
import com.pacioli.core.models.Piece;
import com.pacioli.core.repositories.UserRepository;
import com.pacioli.core.services.DossierService;
import com.pacioli.core.services.PieceService;
import com.pacioli.core.services.serviceImp.mappers.PieceDTOMapper;
import com.pacioli.core.utils.SecurityHelper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.NonNull;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Tag(name = "Pièces", description = "Import, traitement, téléchargement, doublons et statistiques des pièces justificatives.")
@RestController
@RequestMapping("/api/pieces")
public class PieceController {

    @Value("${file.upload.dir:Files/}")
    private String uploadDir;

    @Autowired
    private PieceService pieceService;

    @Autowired
    private DossierService dossierService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PieceDTOMapper pieceDTOMapper;

    @Autowired
    private SecurityHelper securityHelper;

    @Operation(operationId = "piece_getPiecesByDossierId_get_dossier_dossierId", summary = "Lister les pièces d’un dossier",
            description = "Retourne les pièces du dossier triées par date. L’accès au dossier est contrôlé.")
    @GetMapping("/dossier/{dossierId}")
    public List<Piece> getPiecesByDossierId(
            @PathVariable Long dossierId,
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {

        log.info("User {} fetching pieces for dossier: {}", principal.getUsername(), dossierId);

        UUID userId = extractUserIdFromPrincipal(principal);
        Long did = Objects.requireNonNull(dossierId, "dossierId");

        // ✅ SECURITY CHECK: Verify PACIOLI or user has access to this dossier
        boolean hasAccess = securityHelper.isPacioli(principal)
                || dossierService.userHasAccessToDossier(userId, did);

        if (!hasAccess) {
            log.error("User {} attempted to access pieces from unauthorized dossier {}",
                    principal.getUsername(), did);
            throw new SecurityException("User cannot access this dossier");
        }

        return pieceService.getPiecesByDossierIdSortedByDate(did);
    }

    @Operation(operationId = "piece_savePiece_post", summary = "Importer une pièce et son fichier",
            description = "Envoyer multipart/form-data : piece contient les métadonnées JSON sous forme de texte, file contient le document. dossier_id et country sont obligatoires. Le dossier doit être accessible à l’utilisateur. La taille maximale dépend de la configuration de déploiement.")
    @PostMapping
    public ResponseEntity<Piece> savePiece(
            @RequestPart("piece") String pieceData,
            @RequestPart("file") MultipartFile file,
            @RequestParam("dossier_id") Long dossierId,
            @RequestParam("country") String country,
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) throws IOException {

        log.info("User {} uploading piece for dossier: {}", principal.getUsername(), dossierId);

        UUID userId = extractUserIdFromPrincipal(principal);
        Long did = Objects.requireNonNull(dossierId, "dossierId");

        // ✅ SECURITY CHECK: Verify PACIOLI or user has access to this dossier
        boolean hasAccess = securityHelper.isPacioli(principal)
                || dossierService.userHasAccessToDossier(userId, did);

        if (!hasAccess) {
            log.error("User {} attempted to upload to unauthorized dossier {}",
                    principal.getUsername(), did);
            throw new SecurityException("User cannot access this dossier");
        }

        Piece savedPiece = pieceService.savePiece(pieceData, file, did, country);
        return ResponseEntity.ok(savedPiece);
    }

    @Operation(operationId = "piece_saveEcrituresAndFacture_post_save_ecritures_and_facture", summary = "Enregistrer la facture et les écritures d’une pièce",
            description = "Le corps contient le document JSON de traitement. piece_id doit désigner une pièce appartenant à dossier_id. Retourne les détails de la pièce avec facture, écritures et informations de doublon.")
    @PostMapping("/save-ecritures-and-facture")
    public ResponseEntity<PieceDTO> saveEcrituresAndFacture(
            @RequestBody String pieceData,
            @RequestParam(name = "piece_id", required = true) Long pieceId,
            @RequestParam(name = "dossier_id", required = true) Long dossierId,
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {

        UUID userId = extractUserIdFromPrincipal(principal);
        Long pid = Objects.requireNonNull(pieceId, "pieceId");
        Long did = Objects.requireNonNull(dossierId, "dossierId");

        // ✅ SECURITY CHECK: Verify PACIOLI or user has access to this dossier
        boolean hasAccess = securityHelper.isPacioli(principal)
                || dossierService.userHasAccessToDossier(userId, did);

        if (!hasAccess) {
            log.error("User {} attempted to save ecritures in unauthorized dossier {}",
                    principal.getUsername(), did);
            throw new SecurityException("User cannot access this dossier");
        }

        // ✅ ADDITIONAL SECURITY CHECK: Verify the piece belongs to the dossier
        Piece piece = pieceService.getPieceById(pid);
        if (!piece.getDossier().getId().equals(did)) {
            log.error("User {} attempted to access piece {} not belonging to dossier {}",
                    principal.getUsername(), pid, did);
            throw new SecurityException("Piece does not belong to the specified dossier");
        }

        Piece savedPiece = pieceService.saveEcrituresAndFacture(pid, did, pieceData);
        // PieceDTO — JsonBackReference on entity.originalPiece hides duplicate link when serializing Piece
        PieceDTO dto = pieceDTOMapper.toBasicDTO(savedPiece);
        pieceDTOMapper.addFactureDataIfExists(savedPiece, dto);
        pieceDTOMapper.addEcrituresIfExists(savedPiece, dto);
        return ResponseEntity.ok(dto);
    }

    @Operation(operationId = "piece_getPieces_get", summary = "Paginer les pièces accessibles",
            description = "Filtre optionnel dossierId. Sans dossierId, retourne les pièces accessibles à l’utilisateur. page commence à 0 ; size vaut 10 par défaut.")
    @GetMapping
    public ResponseEntity<Page<PieceDTO>> getPieces(
            @RequestParam(required = false) Long dossierId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {

        UUID userId = extractUserIdFromPrincipal(principal);

        if (dossierId != null) {
            Long did = Objects.requireNonNull(dossierId, "dossierId");
            log.info("User {} fetching pieces for dossier: {}", principal.getUsername(), did);

            // ✅ SECURITY CHECK: Verify PACIOLI or user has access to this dossier
            boolean hasAccess = securityHelper.isPacioli(principal)
                    || dossierService.userHasAccessToDossier(userId, did);

            if (!hasAccess) {
                log.error("User {} attempted to access pieces from unauthorized dossier {}",
                        principal.getUsername(), did);
                throw new SecurityException("User cannot access this dossier");
            }

            Pageable pageable = PageRequest.of(page, size);
            Page<PieceDTO> pieceDTOs = pieceService.getPiecesByDossier(did, pageable);
            return ResponseEntity.ok(pieceDTOs);
        } else {
            // Get all pieces across user's accessible dossiers
            log.info("User {} fetching all accessible pieces", principal.getUsername());

            // Sinon, retourner seulement les pièces accessibles par l'utilisateur
            Pageable pageable = PageRequest.of(page, size);
            Page<PieceDTO> pieceDTOs = pieceService.getPiecesForUser(userId, pageable);
            return ResponseEntity.ok(pieceDTOs);
        }
    }

    @Operation(operationId = "piece_getPieceDetails_get_id_details", summary = "Consulter les détails d’une pièce",
            description = "Retourne les métadonnées, la facture, les écritures et les informations de doublon de la pièce accessible.")
    @GetMapping("/{id}/details")
    public ResponseEntity<PieceDTO> getPieceDetails(@PathVariable Long id,
                                                    @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {

        log.info("User {} fetching details for piece: {}", principal.getUsername(), id);

        UUID userId = extractUserIdFromPrincipal(principal);
        Long piecePk = Objects.requireNonNull(id, "id");

        // ✅ SECURITY CHECK: Verify PACIOLI or user has access to this piece's dossier
        Piece piece = pieceService.getPieceById(piecePk);
        Long pieceDossierId = Objects.requireNonNull(
                Objects.requireNonNull(piece.getDossier(), "dossier").getId(), "dossierId");

        boolean hasAccess = securityHelper.isPacioli(principal)
                || dossierService.userHasAccessToDossier(userId, pieceDossierId);

        if (!hasAccess) {
            log.error("User {} attempted to access piece from unauthorized dossier {}",
                    principal.getUsername(), pieceDossierId);
            throw new SecurityException("User cannot access this piece");
        }

        PieceDTO pieceDetails = pieceService.getPieceDetails(piecePk);
        return ResponseEntity.ok(pieceDetails);
    }

    @Operation(operationId = "piece_deletePiece_delete_id", summary = "Supprimer une pièce",
            description = "Supprime la pièce accessible et ses données associées selon les règles du service. Réponse 204 sans contenu.")
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "Opération effectuée, sans contenu", content = @Content)
    })
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deletePiece(@PathVariable Long id,
                                            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {

        log.info("User {} deleting piece: {}", principal.getUsername(), id);

        UUID userId = extractUserIdFromPrincipal(principal);
        Long piecePk = Objects.requireNonNull(id, "id");

        // ✅ SECURITY CHECK: Verify PACIOLI or user has access to this piece's dossier
        Piece piece = pieceService.getPieceById(piecePk);
        Long pieceDossierId = Objects.requireNonNull(
                Objects.requireNonNull(piece.getDossier(), "dossier").getId(), "dossierId");

        boolean hasAccess = securityHelper.isPacioli(principal)
                || dossierService.userHasAccessToDossier(userId, pieceDossierId);

        if (!hasAccess) {
            log.error("User {} attempted to delete piece from unauthorized dossier {}",
                    principal.getUsername(), pieceDossierId);
            throw new SecurityException("User cannot access this piece");
        }

        pieceService.deletePiece(piecePk);
        return ResponseEntity.noContent().build();
    }

    @Operation(operationId = "piece_downloadFileById_get_id_download", summary = "Télécharger le fichier original",
            description = "Réponse binaire application/octet-stream avec Content-Disposition: attachment. Retourne 404 si le fichier est absent.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "404", description = "Ressource introuvable"),
        @ApiResponse(responseCode = "500", description = "Erreur interne ; le corps dépend du gestionnaire d’erreurs")
    })
    @GetMapping("/{id}/download")
    public ResponseEntity<org.springframework.core.io.Resource> downloadFileById(@PathVariable("id") Long pieceId,
                                                                                 @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {

        log.info("User {} downloading file for piece: {}", principal.getUsername(), pieceId);

        try {
            UUID userId = extractUserIdFromPrincipal(principal);
            Long pid = Objects.requireNonNull(pieceId, "pieceId");

            // ✅ SECURITY CHECK: Verify PACIOLI or user has access to this piece's dossier
            Piece piece = pieceService.getPieceById(pid);
            Long pieceDossierId = Objects.requireNonNull(
                    Objects.requireNonNull(piece.getDossier(), "dossier").getId(), "dossierId");

            boolean hasAccess = securityHelper.isPacioli(principal)
                    || dossierService.userHasAccessToDossier(userId, pieceDossierId);

            if (!hasAccess) {
                log.error("User {} attempted to download file from unauthorized piece {}",
                        principal.getUsername(), pid);
                throw new SecurityException("User cannot access this piece");
            }

            // Fetch the Piece
            String filename = piece.getFilename();

            // Locate the file
            Path filePath = Paths.get(uploadDir).resolve(filename).normalize();

            // Check if the file exists and is readable
            if (!Files.exists(filePath) || !Files.isReadable(filePath)) {
                throw new FileNotFoundException("File not found: " + filename);
            }

            // Create a resource
            Resource resource = new UrlResource(Objects.requireNonNull(filePath.toUri()));

            // Return the file as a response
            return ResponseEntity.ok()
                    .contentType(Objects.requireNonNull(MediaType.APPLICATION_OCTET_STREAM))
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                    .body(resource);

        } catch (FileNotFoundException ex) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        } catch (IOException ex) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @Operation(operationId = "piece_getFile_get_pieceId_file", summary = "Afficher le fichier original",
            description = "Réponse binaire avec le type MIME détecté et Content-Disposition: inline. Le cache du navigateur est désactivé.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "404", description = "Ressource introuvable")
    })
    @GetMapping("/{pieceId}/file")
    public ResponseEntity<Resource> getFile(@PathVariable Long pieceId,
                                            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) throws IOException {

        log.info("User {} accessing file for piece: {}", principal.getUsername(), pieceId);

        UUID userId = extractUserIdFromPrincipal(principal);
        Long pid = Objects.requireNonNull(pieceId, "pieceId");

        // ✅ SECURITY CHECK: Verify PACIOLI or user has access to this piece's dossier
        Piece piece = pieceService.getPieceById(pid);
        Long pieceDossierId = Objects.requireNonNull(
                Objects.requireNonNull(piece.getDossier(), "dossier").getId(), "dossierId");

        boolean hasAccess = securityHelper.isPacioli(principal)
                || dossierService.userHasAccessToDossier(userId, pieceDossierId);

        if (!hasAccess) {
            log.error("User {} attempted to access file from unauthorized piece {}",
                    principal.getUsername(), pid);
            throw new SecurityException("User cannot access this piece");
        }

        // Construct the file path
        Path filePath = Paths.get(uploadDir).resolve(piece.getFilename());
        File file = filePath.toFile();

        // Check if the file exists
        if (!file.exists()) {
            return ResponseEntity.notFound().build();
        }

        // Serve the file as a Resource
        Resource resource = new FileSystemResource(file);
        String contentType = Files.probeContentType(file.toPath());
        contentType = contentType == null ? "application/octet-stream" : contentType;

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(contentType))
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + file.getName() + "\"")
                .header(HttpHeaders.CACHE_CONTROL, "no-store, no-cache, must-revalidate, max-age=0")
                .header(HttpHeaders.PRAGMA, "no-cache")
                .header(HttpHeaders.EXPIRES, "0")
                .body(resource);
    }

    @Operation(operationId = "piece_updatePieceStatus_patch_id_status", summary = "Modifier le statut de traitement d’une pièce",
            description = "Le corps contient status et éventuellement motifOfRejection pour un rejet. Ce statut de pièce est distinct de la vérification d’une écriture.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "400", description = "Paramètre ou contenu invalide")
    })
    @PatchMapping("/{id}/status")
    public ResponseEntity<?> updatePieceStatus(
            @PathVariable Long id,
            @RequestBody UpdatePieceStatusRequest requestBody,
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {

        log.info("User {} updating status for piece {} to {}",
                principal.getUsername(), id, requestBody.getStatus());

        UUID userId = extractUserIdFromPrincipal(principal);
        Long piecePk = Objects.requireNonNull(id, "id");

        // ✅ SECURITY CHECK: Verify PACIOLI or user has access to this piece's dossier
        Piece piece = pieceService.getPieceById(piecePk);
        Long pieceDossierId = Objects.requireNonNull(
                Objects.requireNonNull(piece.getDossier(), "dossier").getId(), "dossierId");

        boolean hasAccess = securityHelper.isPacioli(principal)
                || dossierService.userHasAccessToDossier(userId, pieceDossierId);

        if (!hasAccess) {
            log.error("User {} attempted to update status of unauthorized piece {}",
                    principal.getUsername(), piecePk);
            throw new SecurityException("User cannot access this piece");
        }

        Piece updatedPiece = pieceService.updatePieceStatus(piecePk, requestBody.getStatus(),
                requestBody.getMotifOfRejection());

        if (updatedPiece != null) {
            return ResponseEntity.ok(updatedPiece);
        } else {
            return ResponseEntity.badRequest().body("Piece not found or update failed");
        }
    }

    @Operation(operationId = "piece_getPieceStatsByDossier_get_stats_dossier_dossierId", summary = "Consulter les statistiques des pièces d’un dossier",
            description = "Retourne les compteurs par statut pour un dossier accessible.")
    @GetMapping("/stats/dossier/{dossierId}")
    public ResponseEntity<PieceStatsDTO> getPieceStatsByDossier(@PathVariable Long dossierId,
                                                                @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {

        log.info("User {} fetching stats for dossier: {}", principal.getUsername(), dossierId);

        UUID userId = extractUserIdFromPrincipal(principal);
        Long did = Objects.requireNonNull(dossierId, "dossierId");

        // ✅ SECURITY CHECK: Verify PACIOLI or user has access to this dossier
        boolean hasAccess = securityHelper.isPacioli(principal)
                || dossierService.userHasAccessToDossier(userId, did);

        if (!hasAccess) {
            log.error("User {} attempted to access stats from unauthorized dossier {}",
                    principal.getUsername(), did);
            throw new SecurityException("User cannot access this dossier");
        }

        PieceStatsDTO stats = pieceService.getPieceStatsByDossier(did);
        return ResponseEntity.ok(stats);
    }

    @Operation(operationId = "piece_getPieceStatsByCabinet_get_stats_cabinet_cabinetId", summary = "Consulter les statistiques des pièces d’un cabinet",
            description = "Retourne les statistiques des dossiers du cabinet accessible.")
    @GetMapping("/stats/cabinet/{cabinetId}")
    public ResponseEntity<List<PieceStatsDTO>> getPieceStatsByCabinet(@PathVariable Long cabinetId,
                                                                      @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {

        log.info("User {} fetching stats for cabinet: {}", principal.getUsername(), cabinetId);

        UUID userId = extractUserIdFromPrincipal(principal);
        Long cid = Objects.requireNonNull(cabinetId, "cabinetId");

        // ✅ SECURITY CHECK: Verify PACIOLI or user has access to this cabinet
        boolean hasAccess = securityHelper.isPacioli(principal)
                || dossierService.userHasAccessToCabinet(userId, cid);

        if (!hasAccess) {
            log.error("User {} attempted to access stats from unauthorized cabinet {}",
                    principal.getUsername(), cid);
            throw new SecurityException("User cannot access this cabinet");
        }

        List<PieceStatsDTO> stats = pieceService.getPieceStatsByCabinet(cid);
        return ResponseEntity.ok(stats);
    }

    @Operation(operationId = "piece_getPieceFiles_get_pieceId_files", summary = "Télécharger les fichiers d’une pièce en ZIP",
            description = "Retourne une archive application/zip nommée piece_{id}_files.zip. Retourne 404 si aucune archive n’est disponible.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Archive ZIP des fichiers de la pièce",
                content = @Content(mediaType = "application/zip", schema = @io.swagger.v3.oas.annotations.media.Schema(type = "string", format = "binary"))),
        @ApiResponse(responseCode = "404", description = "Ressource introuvable"),
        @ApiResponse(responseCode = "500", description = "Erreur interne ; le corps dépend du gestionnaire d’erreurs")
    })
    @GetMapping("/{pieceId}/files")
    public ResponseEntity<byte[]> getPieceFiles(@PathVariable Long pieceId,
                                                @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {

        log.info("User {} downloading files for piece: {}", principal.getUsername(), pieceId);

        try {
            UUID userId = extractUserIdFromPrincipal(principal);
            Long pid = Objects.requireNonNull(pieceId, "pieceId");

            // ✅ SECURITY CHECK: Verify PACIOLI or user has access to this piece's dossier
            Piece piece = pieceService.getPieceById(pid);
            Long pieceDossierId = Objects.requireNonNull(
                    Objects.requireNonNull(piece.getDossier(), "dossier").getId(), "dossierId");

            boolean hasAccess = securityHelper.isPacioli(principal)
                    || dossierService.userHasAccessToDossier(userId, pieceDossierId);

            if (!hasAccess) {
                log.error("User {} attempted to download files from unauthorized piece {}",
                        principal.getUsername(), pid);
                throw new SecurityException("User cannot access this piece");
            }

            byte[] zipContent = pieceService.getPieceFilesAsZip(pid);

            if (zipContent == null) {
                return ResponseEntity.notFound().build();
            }

            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_TYPE, "application/zip")
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"piece_" + pid + "_files.zip\"")
                    .body(zipContent);

        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @Operation(operationId = "piece_forceNotDuplicate_patch_id_force_not_duplicate", summary = "Forcer une pièce comme non doublon",
            description = "Lève le marquage de doublon pour une pièce accessible. Cette opération modifie la pièce et permet son traitement.")
    @PatchMapping("/{id}/force-not-duplicate")
    public ResponseEntity<Piece> forceNotDuplicate(@PathVariable Long id,
                                                   @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {

        log.info("User {} forcing piece {} as not duplicate", principal.getUsername(), id);

        UUID userId = extractUserIdFromPrincipal(principal);
        Long piecePk = Objects.requireNonNull(id, "id");

        // ✅ SECURITY CHECK: Verify PACIOLI or user has access to this piece's dossier
        Piece piece = pieceService.getPieceById(piecePk);
        Long pieceDossierId = Objects.requireNonNull(
                Objects.requireNonNull(piece.getDossier(), "dossier").getId(), "dossierId");

        boolean hasAccess = securityHelper.isPacioli(principal)
                || dossierService.userHasAccessToDossier(userId, pieceDossierId);

        if (!hasAccess) {
            log.error("User {} attempted to force piece {} as not duplicate without access",
                    principal.getUsername(), piecePk);
            throw new SecurityException("User cannot access this piece");
        }

        Piece updated = pieceService.forcePieceNotDuplicate(piecePk);
        return ResponseEntity.ok(updated);
    }

    @NonNull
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

            UUID id = user.getId();
            if (id == null) {
                log.error("User ID is null for user: {}", username);
                throw new SecurityException("User ID not found");
            }
            log.debug("Successfully extracted user ID: {} for user: {}", id, username);
            return id;

        } catch (SecurityException e) {
            // Re-throw security exceptions
            throw e;
        } catch (Exception e) {
            log.error("Error extracting user ID for username {}: {}", username, e.getMessage(), e);
            throw new SecurityException("Error extracting user information: " + e.getMessage());
        }
    }
}