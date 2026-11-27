package com.pacioli.core.services.serviceImp;

import com.pacioli.core.enums.PieceStatus;
import com.pacioli.core.models.Dossier;
import com.pacioli.core.models.Ecriture;
import com.pacioli.core.models.FactureData;
import com.pacioli.core.models.Line;
import com.pacioli.core.models.Piece;
import com.pacioli.core.repositories.PieceRepository;
import com.pacioli.core.utils.FileContentHashing;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DuplicateDetectionServiceTest {
    @Mock
    private PieceRepository pieceRepository;
    @InjectMocks
    private DuplicateDetectionService service;

    @ParameterizedTest
    @ValueSource(strings = {"invoice.pdf", "INVOICE.PDF", "invoice_copy.pdf", "invoice(1).pdf"})
    void filenamesCannotEstablishDuplicateWhenContentAndInvoiceDiffer(String filename) {
        Piece current = invoice(2L, "INV-002");
        Piece original = invoice(1L, "INV-001");
        current.setOriginalFileName(filename);
        stubHash(current, List.of(current));
        stubInvoice(current, List.of(original, current));

        assertTrue(service.performComprehensiveDuplicateCheck(current).isEmpty());
        verifyNoFilenameOrEntryChecks();
    }

    @Test
    void matchingNumberDateAndTtcDetectDuplicateDespiteDifferentBytesAndFilename() {
        Piece current = invoice(2L, " inv-001 ");
        Piece original = invoice(1L, "INV-001");
        current.setOriginalFileName("another-scan.pdf");
        stubHash(current, List.of(current));
        stubInvoice(current, List.of(original, current));

        assertNotEquals(original.getFileHash(), current.getFileHash());
        assertSame(original, service.performComprehensiveDuplicateCheck(current).orElseThrow());
    }

    @ParameterizedTest
    @ValueSource(strings = {"number", "date", "ttc", "rounding", "punctuation", "leading_zero"})
    void everyInvoiceIdentityFieldMustMatch(String difference) {
        Piece current = invoice(2L, "INV-001");
        Piece original = invoice(1L, "INV-001");
        switch (difference) {
            case "number" -> original.getFactureData().setInvoiceNumber("INV-002");
            case "date" -> original.getFactureData().setInvoiceDate(Date.valueOf("2026-11-26"));
            case "ttc" -> original.getFactureData().setTotalTTC(121.0);
            case "rounding" -> original.getFactureData().setTotalTTC(120.01);
            case "punctuation" -> original.getFactureData().setInvoiceNumber("INV001");
            case "leading_zero" -> original.getFactureData().setInvoiceNumber("INV-1");
        }
        stubHash(current, List.of(current));
        stubInvoice(current, List.of(original, current));

        assertTrue(service.performComprehensiveDuplicateCheck(current).isEmpty());
        verifyNoFilenameOrEntryChecks();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", "BANK-1795770000000", "ERROR-1795770000000"})
    void missingOrGeneratedInvoiceNumbersCannotEstablishDuplicate(String number) {
        Piece current = invoice(2L, number);
        assertTrue(service.checkFunctionalDuplicate(current).isEmpty());
        verifyNoInteractions(pieceRepository);

        current.getFactureData().setInvoiceNumber("INV-001");
        stubInvoice(current, List.of(invoice(1L, number)));
        assertTrue(service.checkFunctionalDuplicate(current).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"date", "ttc", "invoice_data"})
    void incompleteInvoiceDataDoesNotMatch(String missing) {
        Piece current = invoice(2L, "INV-001");
        switch (missing) {
            case "date" -> current.getFactureData().setInvoiceDate(null);
            case "ttc" -> current.getFactureData().setTotalTTC(null);
            case "invoice_data" -> current.setFactureData(null);
        }
        assertTrue(service.checkFunctionalDuplicate(current).isEmpty());
        verifyNoInteractions(pieceRepository);
    }

    @Test
    void identicalBytesAreDuplicateEvenIfAiExtractionDiffers() {
        Piece current = invoice(2L, "INV-002");
        Piece original = invoice(1L, "INV-001");
        current.setOriginalFileName("renamed.pdf");
        current.setFileHash(original.getFileHash());
        stubHash(current, List.of(current, original));

        assertSame(original, service.performComprehensiveDuplicateCheck(current).orElseThrow());
        verify(pieceRepository).findByDossierIdAndFileHash(8L, current.getFileHash());
        verifyNoMoreInteractions(pieceRepository);
    }

    @Test
    void oldestHashMatchRemainsOriginal() {
        Piece current = invoice(1L, "INV-001");
        Piece later = invoice(2L, "INV-001");
        later.setFileHash(current.getFileHash());
        current.setFactureData(null);
        stubHash(current, List.of(later));

        assertTrue(service.performComprehensiveDuplicateCheck(current).isEmpty());
    }

    @Test
    void oldestInvoiceMatchRemainsOriginalEvenWhenExcludedFromQueryResults() {
        Piece current = invoice(1L, "INV-001");
        stubInvoice(current, List.of(invoice(2L, "INV-001")));

        assertTrue(service.checkFunctionalDuplicate(current).isEmpty());
    }

    @Test
    void invoiceOriginalUsesUploadDateBeforeId() {
        Piece current = invoice(1L, "INV-001");
        Piece original = invoice(2L, "INV-001");
        original.setUploadDate(Date.valueOf("2026-11-25"));
        current.setUploadDate(Date.valueOf("2026-11-27"));
        stubInvoice(current, List.of(current, original));

        assertSame(original, service.checkFunctionalDuplicate(current).orElseThrow());
    }

    @Test
    void bankStatementsWithDifferentBytesAreNotDuplicatesDespiteMatchingNamesAndMetadata() {
        Piece current = invoice(2L, "INV-001");
        current.setType("Relevés bancaires");
        stubHash(current, List.of(current));

        assertTrue(service.performComprehensiveDuplicateCheck(current).isEmpty());
        verify(pieceRepository).findByDossierIdAndFileHash(8L, current.getFileHash());
        verifyNoMoreInteractions(pieceRepository);
    }

    @Test
    void accountingEntryAmountsCannotEstablishDuplicate() {
        Piece current = invoice(2L, null);
        current.setFileHash(null);
        Line line = new Line();
        line.setDebit(120.0);
        Ecriture entry = new Ecriture();
        entry.setEntryDate(LocalDate.of(2026, 11, 27));
        entry.setLines(List.of(line));
        current.setEcritures(List.of(entry));

        assertTrue(service.performComprehensiveDuplicateCheck(current).isEmpty());
        verifyNoInteractions(pieceRepository);
    }

    @Test
    void forcedPieceSkipsChecks() {
        Piece current = invoice(2L, "INV-001");
        current.setIsForced(true);
        assertTrue(service.performComprehensiveDuplicateCheck(current).isEmpty());
        verifyNoInteractions(pieceRepository);
    }

    @Test
    void detectedDuplicateKeepsOriginalReferenceAndStatus() {
        Piece current = invoice(2L, "INV-001");
        Piece original = invoice(1L, "INV-001");
        service.markAsDuplicate(current, original);
        assertEquals(PieceStatus.DUPLICATE, current.getStatus());
        assertTrue(current.getIsDuplicate());
        assertSame(original, current.getOriginalPiece());
        verify(pieceRepository).save(current);
    }

    private void stubHash(Piece current, List<Piece> matches) {
        when(pieceRepository.findByDossierIdAndFileHash(8L, current.getFileHash())).thenReturn(matches);
    }

    private void stubInvoice(Piece current, List<Piece> matches) {
        when(pieceRepository.findFunctionalDuplicates(8L, current.getFactureData().getInvoiceDate(),
                current.getFactureData().getTotalTTC())).thenReturn(matches);
    }

    private void verifyNoFilenameOrEntryChecks() {
        verify(pieceRepository, never()).findAllByDossierIdAndOriginalFileNameIgnoreCase(anyLong(), anyString());
        verify(pieceRepository, never()).findSimilarFileNames(anyLong(), anyString(), anyString());
        verify(pieceRepository, never()).findByEcritureData(anyLong(), any(), anyDouble());
        verify(pieceRepository, never()).findByEcritureDataWithTolerance(anyLong(), any(), anyDouble(), anyDouble());
    }

    private static Piece invoice(Long id, String number) {
        Dossier dossier = new Dossier();
        dossier.setId(8L);
        Piece piece = new Piece();
        piece.setId(id);
        piece.setDossier(dossier);
        piece.setOriginalFileName("invoice.pdf");
        piece.setFileHash(FileContentHashing.md5Hex(("file content " + id).getBytes(StandardCharsets.UTF_8)));
        FactureData data = new FactureData();
        data.setInvoiceNumber(number);
        data.setInvoiceDate(Date.valueOf("2026-11-27"));
        data.setTotalTTC(120.0);
        piece.setFactureData(data);
        return piece;
    }
}
