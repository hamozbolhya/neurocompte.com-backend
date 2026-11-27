package com.pacioli.core.services.serviceImp;

import com.pacioli.core.enums.PieceStatus;
import com.pacioli.core.models.Piece;
import com.pacioli.core.repositories.PieceRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.Objects;
import java.util.stream.Stream;

import static com.pacioli.core.utils.InvoiceNumberComparison.hasInvoiceNumber;
import static com.pacioli.core.utils.InvoiceNumberComparison.haveSameInvoiceNumber;

@Service
@Slf4j
public class DuplicateDetectionService {

    private static final String BANK_PIECE_TYPE = "Relevés bancaires";

    @Autowired
    private PieceRepository pieceRepository;

    private static boolean isBankStatement(Piece piece) {
        return piece != null && piece.getType() != null
                && BANK_PIECE_TYPE.equalsIgnoreCase(piece.getType().trim());
    }

    private static final Comparator<Piece> BY_UPLOAD_THEN_ID = Comparator
            .comparing(Piece::getUploadDate, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Piece::getId);

    /** Oldest piece in {@code candidates} (stable tie-break on id). */
    private static Optional<Piece> oldestAmong(List<Piece> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return Optional.empty();
        }
        return candidates.stream()
                .filter(p -> p.getId() != null)
                .min(BY_UPLOAD_THEN_ID);
    }

    /**
     * True duplicate only if {@code self} is not the canonical original: oldest in the whole group
     * (same content or invoice data). Using "oldest among <i>other</i> matches" wrongly
     * marks the first upload as duplicate of the second when two+ files share a hash.
     */
    private static Optional<Piece> duplicateOfCanonicalOriginal(List<Piece> group, Piece self) {
        if (self == null || self.getId() == null) {
            return Optional.empty();
        }
        Optional<Piece> canonical = oldestAmong(Stream.concat(
                group == null ? Stream.empty() : group.stream(), Stream.of(self)).toList());
        if (canonical.isEmpty() || canonical.get().getId().equals(self.getId())) {
            return Optional.empty();
        }
        return canonical;
    }

    /** Label for logs / audit when originalFileName is missing (multipart vs JSON upload). */
    private static String originalDisplayLabel(Piece p) {
        if (p == null) {
            return "?";
        }
        String n = p.getOriginalFileName();
        if (n != null && !n.isBlank()) {
            return n;
        }
        return p.getFilename() != null ? p.getFilename() : "?";
    }

    /**
     * Same file bytes (MD5) already stored in this dossier on another piece.
     */
    private Optional<Piece> checkDuplicateByFileHash(Piece piece) {
        if (piece.getFileHash() == null || piece.getFileHash().isBlank()) {
            return Optional.empty();
        }
        if (piece.getDossier() == null || piece.getDossier().getId() == null) {
            return Optional.empty();
        }
        List<Piece> matches = pieceRepository.findByDossierIdAndFileHash(
                piece.getDossier().getId(), piece.getFileHash().trim());
        Optional<Piece> original = duplicateOfCanonicalOriginal(matches, piece);
        if (original.isPresent()) {
            log.warn("⚠️ Duplicate by MD5 in dossier {}: piece {} matches piece {} (hash prefix {}, original id={}, original label={})",
                    piece.getDossier().getId(), piece.getId(), original.get().getId(),
                    piece.getFileHash().length() > 8 ? piece.getFileHash().substring(0, 8) : piece.getFileHash(),
                    original.get().getId(), originalDisplayLabel(original.get()));
        }
        return original;
    }

    public Optional<Piece> checkFunctionalDuplicate(Piece piece) {

        if (piece == null || piece.getId() == null || piece.getDossier() == null
                || piece.getDossier().getId() == null) {
            return Optional.empty();
        }
        if (Boolean.TRUE.equals(piece.getIsForced())) {
            log.info("⏭ Pièce {} ignorée dans checkFunctionalDuplicate (isForced=true)", piece.getId());
            return Optional.empty();
        }

        // Bank statements have no invoice identity; only identical file content counts.
        if (!isBankStatement(piece) && piece.getFactureData() != null && hasInvoiceNumber(piece)) {
            Optional<Piece> invoiceDuplicate = checkInvoiceDuplicate(piece);
            if (invoiceDuplicate.isPresent()) {
                return invoiceDuplicate;
            }
        }

        log.info("✅ No functional duplicate found for piece {}", piece.getId());
        return Optional.empty();
    }

    /**
     * Check for duplicates based on invoice data (FactureData)
     */
    private Optional<Piece> checkInvoiceDuplicate(Piece piece) {
        Date invoiceDate = piece.getFactureData().getInvoiceDate();
        Double totalTTC = piece.getFactureData().getTotalTTC();
        Long dossierId = piece.getDossier().getId();

        log.info("🔍 Checking for invoice-based duplicate: dossier={}, invoiceDate={}, totalTTC={}",
                dossierId, invoiceDate, totalTTC);

        if (invoiceDate == null || totalTTC == null) {
            log.debug("Missing invoice date or total TTC for piece {}, skipping invoice duplicate check", piece.getId());
            return Optional.empty();
        }

        List<Piece> duplicates = pieceRepository.findFunctionalDuplicates(dossierId, invoiceDate, totalTTC);

        duplicates = eligibleFunctionalMatches(duplicates, piece);

        Optional<Piece> original = duplicateOfCanonicalOriginal(duplicates, piece);
        if (original.isPresent()) {
            Piece originalPiece = original.get();
            log.warn("⚠️ Invoice-based duplicate detected for piece {}: matches piece {} (invoice date: {}, total: {}, original id={}, original label={})",
                    piece.getId(), originalPiece.getId(), invoiceDate, totalTTC,
                    originalPiece.getId(), originalDisplayLabel(originalPiece));
            return Optional.of(originalPiece);
        }

        return Optional.empty();
    }

    public Optional<Piece> performComprehensiveDuplicateCheck(Piece piece) {
        if (piece == null || piece.getId() == null || piece.getDossier() == null
                || piece.getDossier().getId() == null) {
            return Optional.empty();
        }
        if (Boolean.TRUE.equals(piece.getIsForced())) {
            log.info("⏭ Pièce {} ignorée dans performComprehensiveDuplicateCheck (isForced=true)", piece.getId());
            return Optional.empty();
        }

        log.info("🔍 Performing comprehensive duplicate check for piece {} (fileHash={}, originalFileName={})",
                piece.getId(), piece.getFileHash(), piece.getOriginalFileName());

        boolean bank = isBankStatement(piece);

        // Check 1: MD5 content hash (same dossier) — strongest for re-uploaded identical files
        Optional<Piece> hashDuplicate = checkDuplicateByFileHash(piece);
        if (hashDuplicate.isPresent()) {
            Piece orig = hashDuplicate.get();
            log.info("🚫 Duplicate trace: piece {} is duplicate of piece {} (reason=MD5, original={})",
                    piece.getId(), orig.getId(), originalDisplayLabel(orig));
            return hashDuplicate;
        }

        // Different bank statements can share transaction dates and amounts; use MD5 only.
        if (bank) {
            log.debug("Bank statement — using MD5 only for piece {}", piece.getId());
            return Optional.empty();
        }

        // Check 2: Functional duplicates (invoice data)
        Optional<Piece> functionalDuplicate = checkFunctionalDuplicate(piece);
        if (functionalDuplicate.isPresent()) {
            Piece orig = functionalDuplicate.get();
            log.info("🚫 Duplicate trace: piece {} is duplicate of piece {} (reason=functional, original={})",
                    piece.getId(), orig.getId(), originalDisplayLabel(orig));
            return functionalDuplicate;
        }

        log.info("✅ Comprehensive duplicate check passed for piece {}", piece.getId());
        return Optional.empty();
    }

    /** Filter every candidate before choosing an original. */
    private static List<Piece> eligibleFunctionalMatches(List<Piece> candidates, Piece self) {
        return candidates.stream()
                .filter(candidate -> candidate.getId() != null && !candidate.getId().equals(self.getId()))
                .filter(candidate -> haveSameInvoiceNumber(self, candidate))
                .filter(candidate -> Objects.equals(self.getFactureData().getInvoiceDate(),
                        candidate.getFactureData().getInvoiceDate()))
                .filter(candidate -> Objects.equals(self.getFactureData().getTotalTTC(),
                        candidate.getFactureData().getTotalTTC()))
                .toList();
    }

    public void markAsDuplicate(Piece duplicatePiece, Piece originalPiece) {
        log.info("🔗 Marking piece {} as duplicate of piece {}", duplicatePiece.getId(), originalPiece.getId());

        duplicatePiece.setIsDuplicate(true);
        duplicatePiece.setOriginalPiece(originalPiece);
        duplicatePiece.setStatus(PieceStatus.DUPLICATE);

        // Save the changes
        pieceRepository.save(duplicatePiece);

        log.info("✅ Successfully marked piece {} as duplicate", duplicatePiece.getId());
    }

    public boolean isDuplicate(Piece piece) {
        return piece.getIsDuplicate() != null && piece.getIsDuplicate();
    }
}
