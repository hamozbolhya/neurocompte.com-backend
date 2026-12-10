package com.pacioli.core.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.media.Content;


import com.pacioli.core.models.AuditLog;
import com.pacioli.core.repositories.AuditLogRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.UUID;

@Tag(name = "Audit", description = "Consultation paginée du journal des actions.")
@RestController
@RequestMapping("/api/audit")
@CrossOrigin(origins = "*")
public class AuditController {

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Operation(operationId = "audit_getAuditLogs_get", summary = "Rechercher dans le journal d’audit",
            description = "Combine les filtres utilisateur, cabinets source/cible, dossier, entité, action et dates. Les dates ISO incluent une heure ; les bornes sont étendues au début et à la fin de la journée.")
    @GetMapping
    @PreAuthorize("hasRole('PACIOLI')")
    public ResponseEntity<Page<AuditLog>> getAuditLogs(
            @RequestParam(required = false) UUID userId,
            @RequestParam(required = false) Long userCabinetId,
            @RequestParam(required = false) Long targetCabinetId,
            @RequestParam(required = false) Long dossierId,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime endDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        // ✅ Créer un Pageable SANS tri (le tri est déjà dans la requête native)
        Pageable pageable = PageRequest.of(page, size);

        // Ajuster les dates pour inclure toute la journée
        if (startDate != null) {
            startDate = startDate.with(LocalTime.MIN);
        }
        if (endDate != null) {
            endDate = endDate.with(LocalTime.MAX);
        }

        Page<AuditLog> logs = auditLogRepository.searchAuditLogsNative(
                userId, userCabinetId, targetCabinetId, dossierId, entityType, action,
                startDate, endDate, pageable);

        return ResponseEntity.ok(logs);
    }

    @Operation(operationId = "audit_getUserLogs_get_user_userId", summary = "Consulter l’audit d’un utilisateur",
            description = "Pagination à partir de 0 ; résultats triés par date de création décroissante.")
    @GetMapping("/user/{userId}")
    @PreAuthorize("hasRole('PACIOLI')")
    public ResponseEntity<Page<AuditLog>> getUserLogs(
            @PathVariable UUID userId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
        return ResponseEntity.ok(auditLogRepository.findByUserIdOrderByCreatedAtDesc(userId, pageable));
    }

    // ✅ VERSION CORRIGÉE - Pour les logs par cabinet utilisateur
    @Operation(operationId = "audit_getUserCabinetLogs_get_user_cabinet_userCabinetId", summary = "Consulter l’audit par cabinet de l’utilisateur",
            description = "Filtre sur le cabinet de l’auteur de l’action, distinct du cabinet cible.")
    @GetMapping("/user-cabinet/{userCabinetId}")
    @PreAuthorize("hasRole('PACIOLI')")
    public ResponseEntity<Page<AuditLog>> getUserCabinetLogs(
            @PathVariable Long userCabinetId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
        return ResponseEntity.ok(auditLogRepository.findByUserCabinetIdOrderByCreatedAtDesc(userCabinetId, pageable));
    }

    // ✅ VERSION CORRIGÉE - Pour les logs par cabinet cible
    @Operation(operationId = "audit_getTargetCabinetLogs_get_target_cabinet_targetCabinetId", summary = "Consulter l’audit par cabinet cible",
            description = "Filtre sur le cabinet concerné par l’action ; tri par date de création décroissante.")
    @GetMapping("/target-cabinet/{targetCabinetId}")
    @PreAuthorize("hasRole('PACIOLI')")
    public ResponseEntity<Page<AuditLog>> getTargetCabinetLogs(
            @PathVariable Long targetCabinetId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
        return ResponseEntity.ok(auditLogRepository.findByTargetCabinetIdOrderByCreatedAtDesc(targetCabinetId, pageable));
    }

    @Operation(operationId = "audit_getEntityLogs_get_entity_entityType_entityId", summary = "Consulter l’historique d’une entité",
            description = "Identifie une entité par entityType (par exemple Ecriture) et entityId ; tri décroissant par date.")
    @GetMapping("/entity/{entityType}/{entityId}")
    @PreAuthorize("hasRole('PACIOLI')")
    public ResponseEntity<Page<AuditLog>> getEntityLogs(
            @PathVariable String entityType,
            @PathVariable String entityId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
        return ResponseEntity.ok(auditLogRepository.findByEntityTypeAndEntityIdOrderByCreatedAtDesc(
                entityType, entityId, pageable));
    }
}