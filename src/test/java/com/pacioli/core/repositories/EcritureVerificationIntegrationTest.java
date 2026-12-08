package com.pacioli.core.repositories;

import com.pacioli.core.DTO.EcritureDTO;
import com.pacioli.core.Exceptions.ResourceNotFoundException;
import com.pacioli.core.enums.EcritureStatus;
import com.pacioli.core.models.*;
import com.pacioli.core.services.AuditService;
import com.pacioli.core.services.UserService;
import com.pacioli.core.services.serviceImp.EcritureServiceImpl;
import com.pacioli.core.services.serviceImp.LineServiceImpl;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class EcritureVerificationIntegrationTest {
    private static LocalContainerEntityManagerFactoryBean factory;
    private EntityManager em;
    private EcritureRepository repository;
    private EcritureServiceImpl service;
    private LineServiceImpl lineService;
    private AuditService audit;
    private UserService users;
    private User user;
    private Dossier dossier;
    private Ecriture first, second, third, foreign;

    @BeforeAll
    static void createDatabase() {
        factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(new DriverManagerDataSource(
                "jdbc:h2:mem:ecriture_verification;MODE=PostgreSQL;NON_KEYWORDS=USER;DB_CLOSE_DELAY=-1", "sa", ""));
        factory.setPackagesToScan("com.pacioli.core.models");
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setJpaPropertyMap(Map.of(
                "hibernate.hbm2ddl.auto", "create-drop", "hibernate.hbm2ddl.halt_on_error", "true",
                "hibernate.physical_naming_strategy", "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));
        factory.afterPropertiesSet();
    }

    @AfterAll
    static void closeDatabase() { if (factory != null) factory.destroy(); }

    @BeforeEach
    void fixtures() {
        em = factory.getObject().createEntityManager();
        em.getTransaction().begin();
        var repositories = new JpaRepositoryFactory(em);
        repository = repositories.getRepository(EcritureRepository.class);
        audit = mock(AuditService.class);
        users = mock(UserService.class);
        service = new EcritureServiceImpl(repository, repositories.getRepository(LineRepository.class),
                repositories.getRepository(JournalRepository.class), repositories.getRepository(AccountRepository.class),
                repositories.getRepository(PieceRepository.class), audit, users,
                repositories.getRepository(DossierRepository.class));
        lineService = new LineServiceImpl(repositories.getRepository(LineRepository.class), audit, users, repository);
        Cabinet owner = cabinet();
        dossier = dossier(owner);
        user = new User();
        user.setCabinet(owner);
        user.setEmail(UUID.randomUUID() + "@example.test");
        user.setUsername(user.getEmail());
        user.setPassword("unused");
        em.persist(user);
        when(users.getCurrentUser()).thenReturn(user);
        first = entry(dossier, "2026-11-01", "AC");
        line(first, "6122", "Expense", 100, 0);
        line(first, "4411", "Supplier", 0, 100);
        first.setExchangeRate(1.5);
        first.setAmountUpdated(null);
        second = entry(dossier, "2026-11-02", "AC");
        third = entry(dossier, "2025-01-01", "VE");
        foreign = entry(dossier(cabinet()), "2026-11-03", "AC");
        em.flush();
        em.clear();
    }

    @AfterEach
    void rollback() {
        if (em != null) {
            if (em.getTransaction().isActive()) em.getTransaction().rollback();
            em.close();
        }
    }

    @Test
    void navigationSkipsVerifiedWrapsAndNeverCrossesDossiers() {
        assertThat(service.getEcritureDetails(first.getId()).getNextEcritureId()).isEqualTo(second.getId());
        service.verifyEcriture(second.getId());
        em.clear();
        assertThat(service.getEcritureDetails(first.getId()).getNextEcritureId()).isEqualTo(third.getId());
        assertThat(service.getEcritureDetails(third.getId()).getNextEcritureId()).isEqualTo(first.getId());
        service.verifyEcriture(third.getId());
        service.verifyEcriture(first.getId());
        em.clear();
        for (Ecriture entry : List.of(first, second, third)) {
            EcritureDTO result = service.getEcritureDetails(entry.getId());
            assertThat(result.getStatus()).isEqualTo(EcritureStatus.VERIFIED);
            assertThat(result.getNextEcritureId()).isNull();
            assertThat(result.getIsLast()).isTrue();
        }
        assertThat(em.find(Ecriture.class, foreign.getId()).getStatus()).isEqualTo(EcritureStatus.UNVERIFIED);
    }

    @Test
    void finalUnverifiedEntryIsLastAndDoesNotPointToItself() {
        service.verifyEcriture(second.getId());
        service.verifyEcriture(third.getId());
        var result = service.getEcritureDetails(first.getId());
        assertThat(result.getStatus()).isEqualTo(EcritureStatus.UNVERIFIED);
        assertThat(result.getNextEcritureId()).isNull();
        assertThat(result.getIsLast()).isTrue();
    }

    @Test
    void verifyingIsIdempotentAndOnlyChangesStatus() {
        var result = service.verifyEcriture(first.getId());
        assertThat(result.getStatus()).isEqualTo(EcritureStatus.VERIFIED);
        assertThat(result.getNextEcritureId()).isEqualTo(second.getId());
        assertThat(result.getIsLast()).isFalse();
        em.clear();
        service.verifyEcriture(first.getId());
        verify(audit, times(1)).logSuccessWithTargetCabinet(eq(user), eq("VERIFY"), eq("Ecriture"),
                eq(first.getId()), anyString(), eq(Map.of("status", EcritureStatus.UNVERIFIED)),
                eq(Map.of("status", EcritureStatus.VERIFIED)), eq(dossier.getCabinet().getId()), anyString());
        em.flush();
        em.clear();
        Ecriture stored = em.find(Ecriture.class, first.getId());
        assertThat(stored.getStatus()).isEqualTo(EcritureStatus.VERIFIED);
        assertThat(stored.getAmountUpdated()).isNull();
        assertThat(stored.getManuallyUpdated()).isFalse();
        assertThat(stored.getManualUpdateDate()).isNull();
        assertThat(stored.getExchangeRate()).isEqualTo(1.5);
        assertThat(stored.getLines()).extracting(Line::getDebit).containsExactlyInAnyOrder(100.0, 0.0);
        assertThat(stored.getLines()).extracting(Line::getCredit).containsExactlyInAnyOrder(0.0, 100.0);
        assertThat(stored.getPiece().getStatus()).isNull();
    }

    @Test
    void unverifyingIsIdempotentPreservesAccountingAndReopensNavigation() {
        for (Ecriture entry : List.of(first, second, third)) service.verifyEcriture(entry.getId());
        em.clear();
        var result = service.unverifyEcriture(first.getId());
        assertThat(result.getStatus()).isEqualTo(EcritureStatus.UNVERIFIED);
        assertThat(result.getNextEcritureId()).isNull();
        assertThat(result.getIsLast()).isTrue();
        em.clear();
        service.unverifyEcriture(first.getId());
        verify(audit, times(1)).logSuccessWithTargetCabinet(eq(user), eq("UNVERIFY"), eq("Ecriture"),
                eq(first.getId()), anyString(), eq(Map.of("status", EcritureStatus.VERIFIED)),
                eq(Map.of("status", EcritureStatus.UNVERIFIED)), eq(dossier.getCabinet().getId()), anyString());
        em.flush();
        em.clear();
        Ecriture stored = em.find(Ecriture.class, first.getId());
        assertThat(stored.getStatus()).isEqualTo(EcritureStatus.UNVERIFIED);
        assertThat(stored.getEntryDate()).isEqualTo(first.getEntryDate());
        assertThat(stored.getExchangeRate()).isEqualTo(1.5);
        assertThat(stored.getAmountUpdated()).isNull();
        assertThat(stored.getManuallyUpdated()).isFalse();
        assertThat(stored.getManualUpdateDate()).isNull();
        assertThat(stored.getLines()).extracting(Line::getDebit).containsExactlyInAnyOrder(100.0, 0.0);
        assertThat(stored.getLines()).extracting(Line::getCredit).containsExactlyInAnyOrder(0.0, 100.0);
        assertThat(service.getEcritureDetails(second.getId()).getNextEcritureId()).isEqualTo(first.getId());
        assertThat(service.getEcritureDetails(third.getId()).getNextEcritureId()).isEqualTo(first.getId());
        assertThat(service.verifyEcriture(first.getId()).getStatus()).isEqualTo(EcritureStatus.VERIFIED);
    }

    @Test
    void readingLegacyNullAmountUpdatedDoesNotWriteToTheDatabase() {
        var result = service.getEcritureDetails(first.getId());
        assertThat(result.getAmountUpdated()).isFalse();
        assertThat(result.getLines()).hasSize(2);
        assertThat(result.getPiece().getDossierId()).isEqualTo(dossier.getId());
        em.flush();
        em.clear();
        assertThat(em.find(Ecriture.class, first.getId()).getAmountUpdated()).isNull();
        verifyNoInteractions(audit);
    }

    @Test
    void unauthenticatedAndOtherCabinetUsersCannotReadOrVerify() {
        assertThatThrownBy(() -> service.getEcritureDetails(foreign.getId())).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.verifyEcriture(foreign.getId())).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.unverifyEcriture(foreign.getId())).isInstanceOf(AccessDeniedException.class);
        when(users.getCurrentUser()).thenReturn(null);
        assertThatThrownBy(() -> service.getEcritureDetails(first.getId()))
                .isInstanceOf(AuthenticationCredentialsNotFoundException.class);
        assertThatThrownBy(() -> service.verifyEcriture(first.getId()))
                .isInstanceOf(AuthenticationCredentialsNotFoundException.class);
        assertThatThrownBy(() -> service.unverifyEcriture(first.getId()))
                .isInstanceOf(AuthenticationCredentialsNotFoundException.class);
        em.clear();
        assertThat(em.find(Ecriture.class, foreign.getId()).getStatus()).isEqualTo(EcritureStatus.UNVERIFIED);
        verifyNoInteractions(audit);
    }

    @Test
    void pacioliCanVerifyAcrossCabinetsButNavigationStaysInTargetDossier() {
        Role role = new Role();
        role.setName("PACIOLI");
        user.getRoles().add(role);
        var result = service.verifyEcriture(foreign.getId());
        assertThat(result.getStatus()).isEqualTo(EcritureStatus.VERIFIED);
        assertThat(result.getNextEcritureId()).isNull();
        assertThat(result.getIsLast()).isTrue();
    }

    @Test
    void invalidAndMissingIdsHaveSpecificErrors() {
        assertThatThrownBy(() -> service.getEcritureDetails(-1L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.verifyEcriture(0L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.getEcritureDetails(Long.MAX_VALUE)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.verifyEcriture(Long.MAX_VALUE)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.unverifyEcriture(0L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.unverifyEcriture(Long.MAX_VALUE)).isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(audit);
    }

    @Test
    void metadataAndFullEntryUpdatesResetVerification() {
        service.verifyEcriture(first.getId());
        em.clear();
        Ecriture entry = em.find(Ecriture.class, first.getId());
        entry.setEntryDate(LocalDate.parse("2026-11-10"));
        service.updateEcriture(entry);
        em.clear();
        assertThat(em.find(Ecriture.class, first.getId()).getStatus()).isEqualTo(EcritureStatus.UNVERIFIED);
        service.verifyEcriture(first.getId());
        em.clear();
        Ecriture stored = em.find(Ecriture.class, first.getId());
        Ecriture request = new Ecriture();
        request.setEntryDate(stored.getEntryDate());
        request.setJournal(stored.getJournal());
        request.setLines(stored.getLines().stream().map(line -> {
            Line copy = new Line();
            copy.setId(line.getId());
            copy.setAccount(line.getAccount());
            copy.setLabel("Changed label");
            copy.setDebit(line.getDebit());
            copy.setCredit(line.getCredit());
            return copy;
        }).toList());
        service.updateEcriture(first.getId(), request);
        em.clear();
        assertThat(em.find(Ecriture.class, first.getId()).getStatus()).isEqualTo(EcritureStatus.UNVERIFIED);
        assertThat(em.find(Ecriture.class, first.getId()).getLines()).extracting(Line::getLabel)
                .containsOnly("Changed label");
    }

    @Test
    void addingUpdatingAndDeletingLinesResetParentVerification() {
        service.verifyEcriture(first.getId());
        em.clear();
        Ecriture entry = em.find(Ecriture.class, first.getId());
        Line added = new Line();
        added.setEcriture(entry);
        added.setAccount(entry.getLines().get(0).getAccount());
        added.setDebit(0.0);
        added.setCredit(0.0);
        lineService.addLine(added);
        em.clear();
        assertThat(em.find(Ecriture.class, first.getId()).getStatus()).isEqualTo(EcritureStatus.UNVERIFIED);
        service.verifyEcriture(first.getId());
        em.clear();
        added.setLabel("Edited");
        lineService.updateLine(added.getId(), added);
        em.clear();
        assertThat(em.find(Ecriture.class, first.getId()).getStatus()).isEqualTo(EcritureStatus.UNVERIFIED);
        service.verifyEcriture(first.getId());
        em.clear();
        lineService.deleteLine(added.getId());
        em.clear();
        assertThat(em.find(Ecriture.class, first.getId()).getStatus()).isEqualTo(EcritureStatus.UNVERIFIED);
        assertThat(em.find(Line.class, added.getId())).isNull();
    }

    @Test
    void bulkAccountChangeResetsActualLineParentsAndPreservesOtherEntries() {
        service.verifyEcriture(first.getId());
        service.verifyEcriture(second.getId());
        em.clear();
        var lines = em.find(Ecriture.class, first.getId()).getLines();
        Long accountId = lines.get(1).getAccount().getId();
        Long lineId = lines.stream().map(Line::getId).filter(id -> !id.equals(first.getId())).findFirst().orElseThrow();
        service.updateCompte(accountId.toString(), List.of(lineId));
        em.clear();
        assertThat(em.find(Line.class, lineId).getAccount().getId()).isEqualTo(accountId);
        assertThat(em.find(Ecriture.class, first.getId()).getStatus()).isEqualTo(EcritureStatus.UNVERIFIED);
        assertThat(em.find(Ecriture.class, second.getId()).getStatus()).isEqualTo(EcritureStatus.VERIFIED);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void concurrentStatusChangesOnlyTransitionOnce(boolean verifying) throws Exception {
        if (!verifying) service.verifyEcriture(first.getId());
        em.getTransaction().commit();
        var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        var ready = new java.util.concurrent.CountDownLatch(2);
        var start = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.Callable<Integer> verify = () -> {
            EntityManager concurrent = factory.getObject().createEntityManager();
            try {
                concurrent.getTransaction().begin();
                var repo = new JpaRepositoryFactory(concurrent).getRepository(EcritureRepository.class);
                ready.countDown();
                if (!start.await(10, java.util.concurrent.TimeUnit.SECONDS)) throw new IllegalStateException("Start timed out");
                int changed = verifying ? repo.markVerified(first.getId()) : repo.markUnverified(first.getId());
                concurrent.getTransaction().commit();
                return changed;
            } finally {
                if (concurrent.getTransaction().isActive()) concurrent.getTransaction().rollback();
                concurrent.close();
            }
        };
        try {
            var left = executor.submit(verify);
            var right = executor.submit(verify);
            assertThat(ready.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(List.of(left.get(10, java.util.concurrent.TimeUnit.SECONDS),
                    right.get(10, java.util.concurrent.TimeUnit.SECONDS))).containsExactlyInAnyOrder(1, 0);
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
        em.clear();
        assertThat(em.find(Ecriture.class, first.getId()).getStatus()).isEqualTo(verifying ? EcritureStatus.VERIFIED : EcritureStatus.UNVERIFIED);
    }

    @Test
    void failedEditRollsBackBothLineChangeAndVerificationReset() {
        service.verifyEcriture(first.getId());
        em.getTransaction().commit();
        em.clear();
        em.getTransaction().begin();
        Line original = em.find(Ecriture.class, first.getId()).getLines().get(0);
        Long lineId = original.getId();
        String originalLabel = original.getLabel();
        original.setLabel("Uncommitted edit");
        lineService.updateLine(lineId, original);
        em.getTransaction().rollback();
        em.clear();
        assertThat(em.find(Ecriture.class, first.getId()).getStatus()).isEqualTo(EcritureStatus.VERIFIED);
        assertThat(em.find(Line.class, lineId).getLabel()).isEqualTo(originalLabel);
    }

    private Cabinet cabinet() {
        Cabinet result = new Cabinet();
        result.setName(UUID.randomUUID().toString());
        em.persist(result);
        return result;
    }
    private Dossier dossier(Cabinet owner) {
        Dossier result = new Dossier();
        result.setCabinet(owner);
        result.setName(UUID.randomUUID().toString());
        em.persist(result);
        return result;
    }
    private Ecriture entry(Dossier owner, String date, String journalName) {
        Piece piece = new Piece();
        piece.setDossier(owner);
        piece.setFilename(UUID.randomUUID() + ".pdf");
        em.persist(piece);
        Journal journal = new Journal(journalName, "ACHAT", owner.getCabinet(), owner);
        em.persist(journal);
        Ecriture result = new Ecriture();
        result.setPiece(piece);
        result.setJournal(journal);
        result.setEntryDate(LocalDate.parse(date));
        result.setLines(new ArrayList<>());
        em.persist(result);
        return result;
    }
    private void line(Ecriture entry, String code, String label, double debit, double credit) {
        Account account = em.createQuery("select a from Account a where a.dossier = :dossier and a.account = :code", Account.class)
                .setParameter("dossier", entry.getPiece().getDossier()).setParameter("code", code)
                .getResultStream().findFirst().orElseGet(() -> {
                    Account created = new Account();
                    created.setDossier(entry.getPiece().getDossier());
                    created.setAccount(code);
                    em.persist(created);
                    return created;
                });
        Line line = new Line();
        line.setEcriture(entry);
        line.setAccount(account);
        line.setLabel(label);
        line.setDebit(debit);
        line.setCredit(credit);
        em.persist(line);
        entry.getLines().add(line);
    }
}
