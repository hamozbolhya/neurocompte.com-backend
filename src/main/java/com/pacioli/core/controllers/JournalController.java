package com.pacioli.core.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.media.Content;


import com.pacioli.core.DTO.JournalDTO;
import com.pacioli.core.models.Dossier;
import com.pacioli.core.models.Journal;
import com.pacioli.core.services.DossierService;
import com.pacioli.core.services.JournalService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Objects;

@Tag(name = "Journaux", description = "Journaux comptables rattachés à un dossier.")
@RestController
@RequestMapping("/api/journals")
public class JournalController {
    private final JournalService journalService;
    private final DossierService dossierService;

    public JournalController(JournalService journalService, DossierService dossierService) {
        this.journalService = journalService;
        this.dossierService = dossierService;
    }

    @Operation(operationId = "journal_addJournal_post", summary = "Créer un journal",
            description = "dossierId est un paramètre de requête obligatoire. Le corps fournit les attributs du journal ; le dossier est affecté par le serveur.")
    @PostMapping
    public ResponseEntity<Journal> addJournal(
            @RequestParam Long dossierId,
            @RequestBody Journal journal
    ) {
        Long did = Objects.requireNonNull(dossierId, "dossierId");
        Dossier dossier = dossierService.getDossierById(did);
        Journal j = Objects.requireNonNull(journal, "journal");
        j.setDossier(dossier); // Associate the journal with the dossier
        Journal createdJournal = journalService.addJournal(j, did);
        return ResponseEntity.ok(createdJournal);
    }

    @Operation(operationId = "journal_updateJournal_put_id", summary = "Modifier un journal",
            description = "Met à jour le journal identifié dans le chemin.")
    @PutMapping("/{id}")
    public ResponseEntity<Journal> updateJournal(
            @PathVariable Long id,
            @RequestBody Journal updatedJournal) {
        Journal journal = journalService.updateJournal(Objects.requireNonNull(id, "id"),
                Objects.requireNonNull(updatedJournal, "updatedJournal"));
        return ResponseEntity.ok(journal);
    }

    @Operation(operationId = "journal_deleteJournal_delete_id", summary = "Supprimer un journal",
            description = "Supprime le journal selon les règles du service. Réponse 204 sans contenu.")
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "Opération effectuée, sans contenu", content = @Content)
    })
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteJournal(@PathVariable Long id) {
        journalService.deleteJournal(Objects.requireNonNull(id, "id"));
        return ResponseEntity.noContent().build();
    }

    @Operation(operationId = "journal_getAllJournals_get", summary = "Lister les journaux",
            description = "Retourne la liste des journaux comptables.")
    @GetMapping
    public ResponseEntity<List<Journal>> getAllJournals() {
        List<Journal> journals = journalService.getAllJournals();
        return ResponseEntity.ok(journals);
    }

    @Operation(operationId = "journal_getJournalById_get_id", summary = "Consulter un journal",
            description = "Retourne le journal identifié dans le chemin.")
    @GetMapping("/{id}")
    public ResponseEntity<Journal> getJournalById(@PathVariable Long id) {
        Journal journal = journalService.getJournalById(Objects.requireNonNull(id, "id"));
        return ResponseEntity.ok(journal);
    }


    @Operation(operationId = "journal_getJournalsByDossierId_get_dossier", summary = "Lister les journaux d’un dossier",
            description = "Retourne des JournalDTO avec id, name et type ; dossierId est obligatoire.")
    @GetMapping("/dossier")
    public ResponseEntity<List<JournalDTO>> getJournalsByDossierId(@RequestParam Long dossierId) {
        List<Journal> journals = journalService.getJournalsByDossierId(
                Objects.requireNonNull(dossierId, "dossierId"));
        return ResponseEntity.ok(journals.stream()
                .map(this::toDTO)
                .toList());
    }

    private JournalDTO toDTO(Journal journal) {
        JournalDTO dto = new JournalDTO();
        dto.setId(journal.getId());
        dto.setName(journal.getName());
        dto.setType(journal.getType());
        return dto;
    }
}
