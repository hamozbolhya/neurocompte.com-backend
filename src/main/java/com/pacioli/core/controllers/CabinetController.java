package com.pacioli.core.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.media.Content;


import com.pacioli.core.DTO.CabinetDTO;
import com.pacioli.core.DTO.CabinetStatsDTO;
import com.pacioli.core.models.Cabinet;
import com.pacioli.core.models.CabinetContract;
import com.pacioli.core.repositories.CabinetRepository;
import com.pacioli.core.repositories.DossierRepository;
import com.pacioli.core.repositories.PieceRepository;
import com.pacioli.core.services.CabinetService;

import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.NonNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Tag(name = "Cabinets", description = "Cabinets comptables, contrats, quotas, utilisateurs et statistiques.")
@RestController
@RequestMapping("/api/cabinets")
public class CabinetController {
    @Autowired
    private CabinetService cabinetService;
    @Autowired
    private  PieceRepository pieceRepository;
    @Autowired
    private  CabinetRepository cabinetRepository;
    @Autowired
    private DossierRepository dossierRepository;

    @Operation(operationId = "cabinet_addCabinet_post", summary = "Créer un cabinet et son contrat",
            description = "Renseigner les coordonnées, l’ICE et les paramètres de contrat : dates, quota de pièces normales et quota de pages bancaires.")
    @PostMapping
    public Cabinet addCabinet(@RequestBody CabinetRequest request) {
        Optional<Cabinet> existingCabinet = cabinetService.findByIce(request.getIce());
        if (existingCabinet.isPresent()) {
            throw new RuntimeException("Le cabinet avec l'ICE donné existe déjà.");
        }

        Cabinet cabinet = new Cabinet();
        cabinet.setName(request.getName());
        cabinet.setAddress(request.getAddress());
        cabinet.setPhone(request.getPhone());
        cabinet.setIce(request.getIce());
        cabinet.setVille(request.getVille());

        return cabinetService.addCabinet(cabinet, request);
    }

    @Data
    public static class CabinetRequest {
        private String name;
        private String address;
        private String phone;
        private String ice;
        private String ville;
        private LocalDate contractStartDate;
        private LocalDate contractEndDate;
        private Integer normalStatementPieceQuota;
        private Integer bankStatementPageQuota;
    }

    @Operation(operationId = "cabinet_updateCabinet_put_id", summary = "Modifier un cabinet",
            description = "Met à jour les coordonnées et les paramètres contractuels pris en charge. Retourne success et message.")
    @PutMapping("/{id}")
    public ResponseEntity<Map<String, Object>> updateCabinet(
            @PathVariable Long id,
            @RequestBody @NonNull CabinetRequest request) {
        cabinetService.updateCabinet(Objects.requireNonNull(id, "id"), Objects.requireNonNull(request, "request"));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", true);
        body.put("message", "Le cabinet a été mis à jour avec succès.");
        return ResponseEntity.ok(body);
    }

    @Operation(operationId = "cabinet_deleteCabinet_delete_id", summary = "Supprimer un cabinet",
            description = "Supprime le cabinet selon les règles du service. Réponse 204 sans contenu.")
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "Opération effectuée, sans contenu", content = @Content)
    })
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteCabinet(@PathVariable Long id) {
        cabinetService.deleteCabinet(Objects.requireNonNull(id, "id"));
        return ResponseEntity.noContent().build();
    }

    @Operation(operationId = "cabinet_fetchCabinetById_get_id", summary = "Consulter un cabinet",
            description = "Retourne les coordonnées du cabinet et ses informations contractuelles.")
    @GetMapping("/{id}")
    public ResponseEntity<CabinetDTO> fetchCabinetById(@PathVariable Long id) {
        return ResponseEntity.ok(cabinetService.fetchCabinetById(Objects.requireNonNull(id, "id")));
    }

    @Operation(operationId = "cabinet_fetchContractsByCabinetId_get_id_contracts", summary = "Paginer les contrats d’un cabinet",
            description = "Retourne l’historique des contrats, leurs dates, quotas et consommations. Pagination de 50 éléments par défaut.")
    @GetMapping("/{id}/contracts")
    @PreAuthorize("hasAuthority('PACIOLI')")
    public ResponseEntity<Page<CabinetContract>> fetchContractsByCabinetId(
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return ResponseEntity.ok(cabinetService.fetchContractsByCabinetId(Objects.requireNonNull(id, "id"), page, size));
    }

    @Operation(operationId = "cabinet_renewContract_post_id_renew", summary = "Renouveler le contrat d’un cabinet",
            description = "Crée le renouvellement à partir des dates et quotas du corps CabinetRequest. Retourne un message de confirmation.")
    @PostMapping("/{id}/renew")
    @PreAuthorize("hasAuthority('PACIOLI')")
    public ResponseEntity<String> renewContract(@PathVariable Long id, @RequestBody @NonNull CabinetRequest renewalRequest) {
        cabinetService.renewContract(Objects.requireNonNull(id, "id"), renewalRequest);
        return ResponseEntity.ok("Le contrat a été renouvelé avec succès.");
    }

    @Operation(operationId = "cabinet_fetchAllCabinets_get", summary = "Lister les cabinets et leurs contrats",
            description = "Retourne un tableau JSON de cabinets avec leurs contrats, leurs quotas et leurs consommations.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "500", description = "Erreur interne ; le corps dépend du gestionnaire d’erreurs")
    })
    @GetMapping
    @PreAuthorize("hasAuthority('PACIOLI')")
    public ResponseEntity<String> fetchAllCabinets() {
        try {
            List<Cabinet> cabinets = cabinetRepository.findAll();

            // Manual JSON serialization to avoid Hibernate proxy issues
            StringBuilder json = new StringBuilder("[");
            for (int i = 0; i < cabinets.size(); i++) {
                Cabinet cabinet = cabinets.get(i);
                if (i > 0) json.append(",");
                json.append("{")
                        .append("\"id\":").append(cabinet.getId()).append(",")
                        .append("\"name\":\"").append(cabinet.getName() != null ? cabinet.getName().replace("\"", "\\\"") : "").append("\",")
                        .append("\"address\":").append(cabinet.getAddress() != null ? "\"" + cabinet.getAddress().replace("\"", "\\\"") + "\"" : "null").append(",")
                        .append("\"phone\":").append(cabinet.getPhone() != null ? "\"" + cabinet.getPhone() + "\"" : "null").append(",")
                        .append("\"ice\":").append(cabinet.getIce() != null ? "\"" + cabinet.getIce() + "\"" : "null").append(",")
                        .append("\"ville\":").append(cabinet.getVille() != null ? "\"" + cabinet.getVille().replace("\"", "\\\"") + "\"" : "null").append(",")
                        .append("\"contracts\":").append(jsonContracts(cabinet.getContracts()))
                        .append("}");
            }
            json.append("]");

            return ResponseEntity.ok()
                    .header("Content-Type", "application/json")
                    .body(json.toString());

        } catch (Exception e) {
            log.error("Error fetching cabinets: {}", e.getMessage(), e);
            return ResponseEntity.internalServerError().body("[]");
        }
    }

    @Operation(operationId = "cabinet_assignCabinetToUser_post_cabinetId_assign_user_userId", summary = "Rattacher un utilisateur à un cabinet",
            description = "Utilise l’ID numérique du cabinet et l’UUID de l’utilisateur. La réponse actuelle est un message texte, y compris en cas d’erreur métier.")
    @PostMapping("/{cabinetId}/assign-user/{userId}")
    public String assignCabinetToUser(
            @PathVariable Long cabinetId,
            @PathVariable UUID userId) {
        try {
            cabinetService.assignCabinetToUser(Objects.requireNonNull(cabinetId, "cabinetId"),
                    Objects.requireNonNull(userId, "userId"));
            return "Cabinet assigned to user successfully.";
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }

    @Operation(operationId = "cabinet_unassignCabinetFromUser_delete_userId_unassign_cabinet", summary = "Détacher un utilisateur de son cabinet",
            description = "Le paramètre du chemin est l’UUID de l’utilisateur. Retourne un message de confirmation ou 404.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "404", description = "Ressource introuvable")
    })
    @DeleteMapping("/{userId}/unassign-cabinet")
    public ResponseEntity<?> unassignCabinetFromUser(@PathVariable UUID userId) {
        try {
            cabinetService.unassignCabinetFromUser(Objects.requireNonNull(userId, "userId"));
            return ResponseEntity.ok("Cabinet unassigned successfully from user");
        } catch (RuntimeException e) {
            return ResponseEntity.status(404).body(e.getMessage());
        }
    }

    @Operation(operationId = "cabinet_getCabinetStatsForUser_get_cabinetId_stats_userEmail", summary = "Consulter les statistiques du cabinet pour un utilisateur",
            description = "Identifie le cabinet par son ID et l’utilisateur par son adresse email dans le chemin.")
    @GetMapping("/{cabinetId}/stats/{userEmail}")
    public ResponseEntity<CabinetStatsDTO> getCabinetStatsForUser(
            @PathVariable Long cabinetId,
            @PathVariable String userEmail) {

        CabinetStatsDTO stats = cabinetService.getCabinetStatsForUser(Objects.requireNonNull(cabinetId, "cabinetId"),
                userEmail);
        return ResponseEntity.ok(stats);
    }

    @Operation(operationId = "cabinet_getAllCabinetsWithStats_get_with_stats", summary = "Lister les cabinets avec quotas et statistiques",
            description = "Retourne les nombres de pièces et dossiers ainsi que les dates, quotas et consommations du contrat actif ou le plus récent.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Opération réussie"),
        @ApiResponse(responseCode = "500", description = "Erreur interne ; le corps dépend du gestionnaire d’erreurs")
    })
    @GetMapping("/with-stats")
    @PreAuthorize("hasAuthority('PACIOLI')")
    public ResponseEntity<List<Map<String, Object>>> getAllCabinetsWithStats() {
        try {
            List<Cabinet> cabinets = cabinetRepository.findAll();

            List<Map<String, Object>> cabinetList = cabinets.stream()
                    .map(cabinet -> {
                        Map<String, Object> cabinetInfo = new HashMap<>();
                        cabinetInfo.put("id", cabinet.getId());
                        cabinetInfo.put("name", cabinet.getName());

                        // Add some basic stats for the dropdown
                        Long totalPieces = pieceRepository.countByDossierCabinetId(cabinet.getId());
                        Long totalDossiers = dossierRepository.countByCabinetId(cabinet.getId());

                        cabinetInfo.put("totalPieces", totalPieces != null ? totalPieces : 0L);
                        cabinetInfo.put("totalDossiers", totalDossiers != null ? totalDossiers : 0L);
                        
                        if (cabinet.getContracts() != null && !cabinet.getContracts().isEmpty()) {
                            // Find active contract or latest
                            com.pacioli.core.models.CabinetContract active = cabinet.getContracts().stream()
                                    .filter(com.pacioli.core.models.CabinetContract::isActive)
                                    .findFirst()
                                    .orElse(cabinet.getContracts().get(cabinet.getContracts().size() - 1));
                            
                            cabinetInfo.put("contractStartDate", active.getStartDate());
                            cabinetInfo.put("contractEndDate", active.getEndDate());
                            cabinetInfo.put("normalStatementPieceQuota", active.getNormalStatementPieceQuota());
                            cabinetInfo.put("bankStatementPageQuota", active.getBankStatementPageQuota());
                            cabinetInfo.put("normalStatementPieceConsumption", active.getNormalStatementPieceConsumption() != null ? active.getNormalStatementPieceConsumption() : 0L);
                            cabinetInfo.put("bankStatementPageConsumption", active.getBankStatementPageConsumption() != null ? active.getBankStatementPageConsumption() : 0L);
                        }

                        return cabinetInfo;
                    })
                    .collect(Collectors.toList());

            return ResponseEntity.ok(cabinetList);

        } catch (Exception e) {
            log.error("Error fetching cabinets with stats: {}", e.getMessage(), e);
            return ResponseEntity.internalServerError().build();
        }
    }

    private String jsonContracts(List<com.pacioli.core.models.CabinetContract> contracts) {
        if (contracts == null || contracts.isEmpty()) return "[]";
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < contracts.size(); i++) {
            com.pacioli.core.models.CabinetContract c = contracts.get(i);
            if (i > 0) sb.append(",");
            sb.append("{")
                    .append("\"id\":").append(c.getId()).append(",")
                    .append("\"startDate\":\"").append(c.getStartDate()).append("\",")
                    .append("\"endDate\":\"").append(c.getEndDate()).append("\",")
                    .append("\"normalStatementPieceQuota\":").append(c.getNormalStatementPieceQuota()).append(",")
                    .append("\"bankStatementPageQuota\":").append(c.getBankStatementPageQuota()).append(",")
                    .append("\"normalStatementPieceConsumption\":").append(c.getNormalStatementPieceConsumption() != null ? c.getNormalStatementPieceConsumption() : 0).append(",")
                    .append("\"bankStatementPageConsumption\":").append(c.getBankStatementPageConsumption() != null ? c.getBankStatementPageConsumption() : 0).append(",")
                    .append("\"active\":").append(c.isActive())
                    .append("}");
        }
        sb.append("]");
        return sb.toString();
    }
}
