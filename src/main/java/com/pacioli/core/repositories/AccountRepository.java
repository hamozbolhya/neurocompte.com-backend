package com.pacioli.core.repositories;

import com.pacioli.core.models.Account;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AccountRepository extends JpaRepository<Account, Long> {
    List<Account> findByJournalId(Long journalId); // Find accounts by journal ID

    @Query("SELECT a FROM Account a WHERE a.dossier.id = :dossierId")
    List<Account> findByDossierId(@Param("dossierId") Long dossierId);

    @Query("SELECT a FROM Account a WHERE a.account = :account AND a.dossier.id = :dossierId")
    Account findByAccountAndDossierId(@Param("account") String account, @Param("dossierId") Long dossierId);

    @Query("SELECT a FROM Account a WHERE a.account IN :accounts AND a.dossier.id = :dossierId")
    List<Account> findByAccountInAndDossierId(@Param("accounts") List<String> accounts,
            @Param("dossierId") Long dossierId);

    /**
     * Transaction-scoped PostgreSQL advisory lock keyed on (dossier, account number).
     * Held until the surrounding transaction commits/rolls back, so a concurrent transaction
     * waits in the database (deadlock-detectable) instead of on a JVM lock.
     */
    @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(CAST(:dossierId AS integer), hashtext(:account))", nativeQuery = true)
    Integer lockAccountForTransaction(@Param("dossierId") Long dossierId, @Param("account") String account);

}
