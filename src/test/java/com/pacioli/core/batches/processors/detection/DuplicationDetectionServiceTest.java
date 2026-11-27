package com.pacioli.core.batches.processors.detection;

import com.pacioli.core.models.Dossier;
import com.pacioli.core.models.FactureData;
import com.pacioli.core.models.Piece;
import com.pacioli.core.repositories.PieceRepository;
import com.pacioli.core.utils.FileContentHashing;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DuplicationDetectionServiceTest {
    @Mock
    private PieceRepository pieceRepository;
    @InjectMocks
    private DuplicationDetectionService service;

    @ParameterizedTest
    @ValueSource(strings = {"Facture", "Relevés bancaires"})
    void sameFilenameWithDifferentContentIsNotDuplicate(String type) {
        Piece original = piece(1L, "INV-001");
        Piece current = piece(2L, "INV-001");
        current.setType(type);
        original.setFileHash(hash("original content"));
        current.setFileHash(hash("different content"));
        when(pieceRepository.findByDossierIdAndFileHash(8L, current.getFileHash())).thenReturn(List.of(current));

        assertTrue(service.findOriginalPiece(current).isEmpty());
        verify(pieceRepository).findByDossierIdAndFileHash(8L, current.getFileHash());
        verifyNoMoreInteractions(pieceRepository);
    }

    @Test
    void filenameAloneWithoutHashDoesNotTriggerDetection() {
        Piece current = piece(2L, "INV-001");
        assertTrue(service.findOriginalPiece(current).isEmpty());
        verifyNoInteractions(pieceRepository);
    }

    @Test
    void forcedPieceSkipsDuplicateChecks() {
        Piece current = piece(2L, "INV-001");
        current.setFileHash(hash("same content"));
        current.setIsForced(true);

        assertTrue(service.findOriginalPiece(current).isEmpty());
        verifyNoInteractions(pieceRepository);
    }

    @Test
    void identicalBytesAreDetectedBeforeExtractionRegardlessOfFilename() {
        Piece current = piece(2L, null);
        Piece original = piece(1L, "INV-001");
        current.setOriginalFileName("renamed.pdf");
        current.setFileHash(hash("same content"));
        original.setFileHash(current.getFileHash());
        when(pieceRepository.findByDossierIdAndFileHash(8L, current.getFileHash()))
                .thenReturn(List.of(current, original));

        assertSame(original, service.findOriginalPiece(current).orElseThrow());
    }

    @Test
    void oldestUploadRemainsOriginalEvenWhenQueryOnlyContainsLaterCopies() {
        Piece current = piece(1L, "INV-001");
        Piece later = piece(2L, "INV-001");
        current.setFileHash(hash("same content"));
        later.setFileHash(current.getFileHash());
        when(pieceRepository.findByDossierIdAndFileHash(8L, current.getFileHash()))
                .thenReturn(List.of(later));

        assertTrue(service.findOriginalPiece(current).isEmpty());
    }

    private static String hash(String content) {
        return FileContentHashing.md5Hex(content.getBytes(StandardCharsets.UTF_8));
    }

    private static Piece piece(Long id, String number) {
        Dossier dossier = new Dossier();
        dossier.setId(8L);
        Piece piece = new Piece();
        piece.setId(id);
        piece.setDossier(dossier);
        piece.setFilename("stored-" + id + ".pdf");
        piece.setOriginalFileName("invoice.pdf");
        FactureData data = new FactureData();
        data.setInvoiceNumber(number);
        piece.setFactureData(data);
        return piece;
    }
}
