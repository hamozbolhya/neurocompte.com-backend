package com.pacioli.core.batches.processors.detection;

import com.pacioli.core.enums.PieceStatus;
import com.pacioli.core.models.Piece;
import com.pacioli.core.repositories.PieceRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Slf4j
@Component
public class DuplicationDetectionService {

    private static final Comparator<Piece> BY_UPLOAD_THEN_ID = Comparator
            .comparing(Piece::getUploadDate, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Piece::getId);

    @Autowired
    private PieceRepository pieceRepository;

    public boolean isDuplicate(Piece piece) {
        return findOriginalPiece(piece).isPresent();
    }

    /**
     * Returns the canonical original piece if {@code piece} is a duplicate,
     * or empty if it is the original (oldest) or no match exists.
     */
    public Optional<Piece> findOriginalPiece(Piece piece) {
        if (piece == null || piece.getId() == null) {
            return Optional.empty();
        }

        if (Boolean.TRUE.equals(piece.getIsForced())) {
            log.info("⏭ Pièce {} ignorée dans findOriginalPiece (batch, isForced=true)", piece.getId());
            return Optional.empty();
        }

        // Before AI extraction, only identical uploaded bytes can establish a duplicate.
        return findOriginalByFileHash(piece);
    }

    /**
     * Mark a piece as duplicate: set flag + reference + status, then save.
     */
    public void markAsDuplicate(Piece duplicatePiece, Piece originalPiece) {
        duplicatePiece.setIsDuplicate(true);
        duplicatePiece.setOriginalPiece(originalPiece);
        duplicatePiece.setStatus(PieceStatus.DUPLICATE);
        pieceRepository.save(duplicatePiece);

        log.info("🔗 Batch: marked piece {} as duplicate of piece {} ({})",
                duplicatePiece.getId(), originalPiece.getId(),
                originalPiece.getOriginalFileName() != null ? originalPiece.getOriginalFileName() : originalPiece.getFilename());
    }

    private Optional<Piece> findOriginalByFileHash(Piece piece) {
        if (piece.getFileHash() == null || piece.getFileHash().isBlank()
                || piece.getDossier() == null || piece.getDossier().getId() == null) {
            return Optional.empty();
        }
        Long dossierId = piece.getDossier().getId();
        List<Piece> sameHashPieces = pieceRepository.findByDossierIdAndFileHash(dossierId, piece.getFileHash().trim());
        Optional<Piece> canonical = java.util.stream.Stream.concat(sameHashPieces.stream(), java.util.stream.Stream.of(piece))
                .filter(p -> p.getId() != null)
                .min(BY_UPLOAD_THEN_ID);
        if (canonical.isPresent() && !canonical.get().getId().equals(piece.getId())) {
            log.info("Detected duplicate by file hash in dossier {}: piece {} -> original {}",
                    dossierId, piece.getId(), canonical.get().getId());
            return canonical;
        }
        return Optional.empty();
    }
}
