package com.pacioli.core.controllers;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.media.Content;


import com.pacioli.core.models.Account;
import com.pacioli.core.repositories.UserRepository;
import com.pacioli.core.services.AccountService;
import com.pacioli.core.services.DossierService;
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
@Tag(name = "Comptes comptables", description = "Plan comptable et comptes associés aux dossiers et journaux.")
@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    @Autowired
    private UserRepository userRepository;
    @Autowired
    private AccountService accountService;
    @Autowired
    private DossierService dossierService;

    @Autowired
    private SecurityHelper securityHelper;

    // Get All Accounts
    @Operation(operationId = "account_getAllAccounts_get", summary = "Lister les comptes comptables",
            description = "Retourne la liste des comptes du référentiel.")
    @GetMapping
    public ResponseEntity<List<Account>> getAllAccounts() {
        List<Account> accounts = accountService.getAllAccounts();
        return ResponseEntity.ok(accounts);
    }

    @Operation(operationId = "account_getAccountsByDossierId_get_by_dossier_dossierId", summary = "Lister les comptes d’un dossier",
            description = "Contrôle l’accès au dossier avant de retourner son plan comptable.")
    @GetMapping("/by-dossier/{dossierId}")
    public ResponseEntity<List<Account>> getAccountsByDossierId(
            @PathVariable Long dossierId,
            @AuthenticationPrincipal org.springframework.security.core.userdetails.User principal) {

        log.info("User {} fetching accounts for dossier: {}", principal.getUsername(), dossierId);

        UUID userId = Objects.requireNonNull(extractUserIdFromPrincipal(principal), "userId");
        Long did = Objects.requireNonNull(dossierId, "dossierId");

        // ✅ SECURITY CHECK: Verify PACIOLI or user has access to this dossier
        boolean hasAccess = securityHelper.isPacioli(principal)
                || dossierService.userHasAccessToDossier(userId, did);

        if (!hasAccess) {
            log.error("User {} attempted to access accounts from unauthorized dossier {}",
                    principal.getUsername(), did);
            throw new SecurityException("User cannot access this dossier");
        }

        List<Account> accounts = accountService.getAccountsByDossierId(did);
        return ResponseEntity.ok(accounts);
    }

    // Create Account
    @Operation(operationId = "account_createAccount_post", summary = "Créer un compte comptable",
            description = "Crée le compte à partir de son numéro, libellé et rattachements fournis.")
    @PostMapping
    public ResponseEntity<Account> createAccount(@RequestBody Account account) {
        Account createdAccount = accountService.createAccount(Objects.requireNonNull(account, "account"));
        return ResponseEntity.ok(createdAccount);
    }

    // Update Account
    @Operation(operationId = "account_updateAccount_put_id", summary = "Modifier un compte comptable",
            description = "Met à jour le compte identifié dans le chemin avec les données fournies.")
    @PutMapping("/{id}")
    public ResponseEntity<Account> updateAccount(
            @PathVariable Long id,
            @RequestBody Account updatedAccount) {
        Account account = accountService.updateAccount(Objects.requireNonNull(id, "id"),
                Objects.requireNonNull(updatedAccount, "updatedAccount"));
        return ResponseEntity.ok(account);
    }

    // Delete Account
    @Operation(operationId = "account_deleteAccounts_delete", summary = "Supprimer plusieurs comptes",
            description = "Le corps est un tableau d’IDs numériques de comptes. Réponse 204 sans contenu.")
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "Opération effectuée, sans contenu", content = @Content)
    })
    @DeleteMapping
    public ResponseEntity<Void> deleteAccounts(@RequestBody List<Long> ids) {
        accountService.deleteAccounts(Objects.requireNonNull(ids, "ids"));
        return ResponseEntity.noContent().build();
    }

    // Find Account by ID
    @Operation(operationId = "account_findAccountById_get_id", summary = "Consulter un compte",
            description = "Retourne le compte identifié par son ID numérique, distinct du numéro de compte.")
    @GetMapping("/{id}")
    public ResponseEntity<Account> findAccountById(@PathVariable Long id) {
        Account account = accountService.findAccountById(Objects.requireNonNull(id, "id"));
        return ResponseEntity.ok(account);
    }

    // Find Accounts by Journal ID
    @Operation(operationId = "account_findAccountsByJournalId_get_journal_journalId", summary = "Lister les comptes d’un journal",
            description = "Retourne les comptes associés au journal demandé.")
    @GetMapping("/journal/{journalId}")
    public ResponseEntity<List<Account>> findAccountsByJournalId(@PathVariable Long journalId) {
        List<Account> accounts = accountService.findAccountsByJournalId(journalId);
        return ResponseEntity.ok(accounts);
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
