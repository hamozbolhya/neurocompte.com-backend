package com.pacioli.core.repositories;

import com.pacioli.core.DTO.EcritureDTO;
import com.pacioli.core.DTO.EcritureExportDTO;
import com.pacioli.core.DTO.EcritureFilter;
import com.pacioli.core.enums.EcritureStatus;
import com.pacioli.core.models.*;
import com.pacioli.core.services.serviceImp.EcritureServiceImpl;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.*;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class EcritureFilterIntegrationTest {
    private static LocalContainerEntityManagerFactoryBean factory;
    private EntityManager em;
    private EcritureServiceImpl service;
    private Cabinet cabinet;
    private Dossier dossier;
    private Exercise exercise;
    private Ecriture first;
    private Ecriture second;

    @BeforeAll
    static void createDatabase() {
        factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(new DriverManagerDataSource(
                "jdbc:h2:mem:ecriture_filter;MODE=PostgreSQL;NON_KEYWORDS=USER;DB_CLOSE_DELAY=-1", "sa", ""));
        factory.setPackagesToScan("com.pacioli.core.models");
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setJpaPropertyMap(Map.of(
                "hibernate.hbm2ddl.auto", "create-drop",
                "hibernate.hbm2ddl.halt_on_error", "true",
                "hibernate.physical_naming_strategy", "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));
        factory.afterPropertiesSet();
    }

    @AfterAll
    static void closeDatabase() {
        if (factory != null) factory.destroy();
    }

    @BeforeEach
    void createFixtures() {
        em = factory.getObject().createEntityManager();
        em.getTransaction().begin();
        EcritureRepository repository = new JpaRepositoryFactory(em).getRepository(EcritureRepository.class);
        service = new EcritureServiceImpl(repository, null, null, null, null, null, null, null);
        cabinet = cabinet();
        dossier = dossier(cabinet);
        exercise = new Exercise();
        exercise.setDossier(dossier);
        exercise.setStartDate(LocalDate.of(2026, 1, 1));
        exercise.setEndDate(LocalDate.of(2026, 12, 31));
        em.persist(exercise);
        first = entry(dossier, "2026-11-01", "AC");
        line(first, "6122", "Steel 100%_ready!", 100.0, 0.0);
        line(first, "6123", "Steel parts", 100.0, 0.0);
        line(first, "4411", "Supplier", 0.0, 200.0);
        second = entry(dossier, "2026-11-04", "AC");
        line(second, "6124", "Steel plates", 200.0, 0.0);
        line(entry(dossier, "2026-12-01", "VE"), "7122", "Sales", 0.0, 100.0);
        line(entry(dossier, "2025-11-01", "AC"), "6122", "Previous year", 100.0, 0.0);
        line(entry(dossier(cabinet), "2026-11-01", "AC"), "6122", "Other dossier", 100.0, 0.0);
        line(entry(dossier(cabinet()), "2026-11-01", "AC"), "6122", "Other cabinet", 100.0, 0.0);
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
    void appliesAllFiltersAndReturnsOnlyMatchingLinesWithoutChangingStoredLines() {
        var result = search(new EcritureFilter(LocalDate.parse("2026-11-01"), LocalDate.parse("2026-11-04"),
                " aC ", "61", " STEEL ", 100.0, 0.0), 0, 20);
        assertThat(result.getTotalElements()).isEqualTo(1);
        assertThat(result.getContent()).extracting(EcritureDTO::getId).containsExactly(first.getId());
        assertThat(result.getContent().get(0).getLines()).hasSize(2);
        assertThat(em.find(Ecriture.class, first.getId()).getLines()).hasSize(3);
    }

    @Test
    void datesAreInclusiveAndCanBeUsedSeparately() {
        assertThat(search(new EcritureFilter(date("2026-11-01"), date("2026-11-04"), null, null, null, null, null), 0, 20)
                .getContent()).extracting(EcritureDTO::getId).containsExactly(first.getId(), second.getId());
        assertThat(search(new EcritureFilter(null, date("2026-11-01"), null, null, null, null, null), 0, 20)
                .getContent()).extracting(EcritureDTO::getId).containsExactly(first.getId());
        assertThat(search(new EcritureFilter(date("2026-11-04"), null, null, null, null, null, null), 0, 20)
                .getTotalElements()).isEqualTo(2);
    }

    @Test
    void scopesByDossierCabinetAndExerciseEvenWithoutAdditionalFilters() {
        assertThat(search(emptyFilter(), 0, 20).getTotalElements()).isEqualTo(3);
        assertThat(service.filterEcritures(null, cabinet.getId(), dossier.getId(), emptyFilter(), 0, 20)
                .getTotalElements()).isEqualTo(4);
        assertThat(service.filterEcritures(exercise.getId(), cabinet.getId(), -1L, emptyFilter(), 0, 20)).isEmpty();
        assertThat(service.filterEcritures(exercise.getId(), -1L, dossier.getId(), emptyFilter(), 0, 20)).isEmpty();
        assertThat(service.filterEcritures(-1L, cabinet.getId(), dossier.getId(), emptyFilter(), 0, 20)).isEmpty();
    }

    @Test
    void lineConditionsMustMatchTheSameRow() {
        // The entry has account 6122 and credit 200, but on different lines.
        assertThat(search(new EcritureFilter(null, null, null, "6122", null, null, 200.0), 0, 20)).isEmpty();
        assertThat(search(new EcritureFilter(null, null, null, "6122", "Supplier", null, null), 0, 20)).isEmpty();
    }

    @Test
    void exactDebitAndCreditFiltersIncludeZero() {
        var credits = search(new EcritureFilter(null, null, null, null, null, 0.0, 200.0), 0, 20);
        assertThat(credits.getTotalElements()).isEqualTo(1);
        assertThat(credits.getContent().get(0).getLines()).hasSize(1);
        assertThat(credits.getContent().get(0).getLines().get(0).getAccount().getAccount()).isEqualTo("4411");
        assertThat(search(new EcritureFilter(null, null, null, null, null, 100.01, null), 0, 20)).isEmpty();
    }

    @Test
    void paginationCountsEntriesOnceAndOutOfRangePagesAreEmpty() {
        EcritureFilter filter = new EcritureFilter(null, null, "a", "61", null, null, null);
        var page0 = search(filter, 0, 1);
        var page1 = search(filter, 1, 1);
        assertThat(page0.getTotalElements()).isEqualTo(2);
        assertThat(page0.getContent()).extracting(EcritureDTO::getId).containsExactly(first.getId());
        assertThat(page1.getContent()).extracting(EcritureDTO::getId).containsExactly(second.getId());
        assertThat(search(filter, 5, 1)).isEmpty();
    }

    @Test
    void treatsWildcardCharactersAsLiteralTextAndIgnoresBlankFilters() {
        var result = search(new EcritureFilter(null, null, null, null, "100%_ready!", null, null), 0, 20);
        assertThat(result.getTotalElements()).isEqualTo(1);
        assertThat(result.getContent().get(0).getLines()).hasSize(1);
        assertThat(search(new EcritureFilter(null, null, " ", "", "\t", null, null), 0, 20)
                .getTotalElements()).isEqualTo(3);
    }

    @Test
    void rejectsInvalidRangesPaginationAndNonFiniteAmounts() {
        assertBadRequest(new EcritureFilter(date("2026-11-04"), date("2026-11-01"), null, null, null, null, null), 0, 20);
        assertBadRequest(emptyFilter(), -1, 20);
        assertBadRequest(emptyFilter(), 0, 0);
        assertBadRequest(new EcritureFilter(null, null, null, null, null, Double.NaN, null), 0, 20);
        assertBadRequest(new EcritureFilter(null, null, null, null, null, null, Double.POSITIVE_INFINITY), 0, 20);
    }

    @Test
    void filtersStatusBeforePaginationAndKeepsAllLinesAndScope() {
        em.find(Ecriture.class, first.getId()).setStatus(EcritureStatus.VERIFIED);
        em.flush();
        var verified = new EcritureFilter(null, null, null, null, null, null, null, EcritureStatus.VERIFIED);
        var unverified = new EcritureFilter(null, null, null, null, null, null, null, EcritureStatus.UNVERIFIED);
        var result = search(verified, 0, 1);
        assertThat(result.getTotalElements()).isEqualTo(1);
        assertThat(result.getContent()).extracting(EcritureDTO::getId).containsExactly(first.getId());
        assertThat(result.getContent().get(0).getLines()).hasSize(3);
        assertThat(search(verified, 1, 1)).isEmpty();
        assertThat(search(unverified, 0, 1).getTotalElements()).isEqualTo(2);
        assertThat(search(unverified, 0, 1).getContent()).extracting(EcritureDTO::getId)
                .containsExactly(second.getId());
        assertThat(search(unverified, 1, 1).getContent()).hasSize(1);
        assertThat(search(new EcritureFilter(null, null, "AC", "6122", null, null, null,
                EcritureStatus.UNVERIFIED), 0, 20)).isEmpty();
        assertThat(service.filterEcritures(exercise.getId(), cabinet.getId(), -1L, verified, 0, 20)).isEmpty();
        assertThat(search(emptyFilter(), 0, 20).getTotalElements()).isEqualTo(3);
    }

    @Test
    void exportFiltersValidationStatusWithoutLosingLinesOrAccountingFields() {
        em.find(Ecriture.class, first.getId()).setStatus(EcritureStatus.VERIFIED);
        em.flush();
        var end = date("2026-12-31");
        var verified = service.exportEcritures(dossier.getId(), exercise.getId(), null, null, end, EcritureStatus.VERIFIED);
        assertThat(verified).hasSize(3);
        assertThat(verified).extracting(EcritureExportDTO::getLineLabel)
                .containsExactlyInAnyOrder("Steel 100%_ready!", "Steel parts", "Supplier");
        assertThat(verified).extracting(EcritureExportDTO::getDebit).containsExactlyInAnyOrder(100.0, 100.0, 0.0);
        assertThat(service.exportEcritures(dossier.getId(), exercise.getId(), null, null, end, EcritureStatus.UNVERIFIED))
                .extracting(EcritureExportDTO::getLineLabel).containsExactlyInAnyOrder("Steel plates", "Sales");
        assertThat(service.exportEcritures(dossier.getId(), exercise.getId(), null, null, end, null)).hasSize(5);
        assertThat(service.exportEcritures(dossier.getId(), null, null, null, end, null)).hasSize(6);
        assertThat(service.exportEcritures(dossier.getId(), exercise.getId(), second.getJournal().getId(), null, end, EcritureStatus.VERIFIED)).isEmpty();
        assertThat(service.exportEcritures(dossier.getId(), exercise.getId(), null, date("2026-11-02"), end, EcritureStatus.VERIFIED)).isEmpty();
        assertThat(service.exportEcritures(-1L, exercise.getId(), null, null, end, EcritureStatus.VERIFIED)).isEmpty();
    }

    private void assertBadRequest(EcritureFilter filter, int page, int size) {
        assertThatThrownBy(() -> search(filter, page, size)).isInstanceOf(IllegalArgumentException.class);
    }

    private Page<EcritureDTO> search(EcritureFilter filter, int page, int size) {
        return service.filterEcritures(exercise.getId(), cabinet.getId(), dossier.getId(), filter, page, size);
    }

    private static EcritureFilter emptyFilter() { return new EcritureFilter(null, null, null, null, null, null, null); }
    private static LocalDate date(String value) { return LocalDate.parse(value); }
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
