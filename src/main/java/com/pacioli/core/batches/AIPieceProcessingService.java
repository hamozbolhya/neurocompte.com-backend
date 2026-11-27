package com.pacioli.core.batches;

import com.pacioli.core.config.batch.BatchProcessingConfig;
import com.pacioli.core.enums.PieceStatus;
import com.pacioli.core.models.Piece;
import com.pacioli.core.repositories.PieceRepository;
import com.pacioli.core.services.PieceService;
import com.pacioli.core.services.serviceImp.DuplicateDetectionService;
import com.pacioli.core.batches.processors.AIResponseProcessor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Scheduled entry points for AI piece processing.
 * <p>
 * These methods are deliberately NOT {@code @Transactional}: they fan work out to worker threads and block on
 * the result for up to 10 minutes. Wrapping that in a transaction pinned one pool connection per scheduler
 * for the whole batch (HikariCP leak detection flagged it in prod). Repository calls open their own
 * short transactions; each worker manages its own transactional boundaries.
 */
@Service
@Slf4j
@EnableScheduling
public class AIPieceProcessingService {
    @Autowired
    private BatchProcessingConfig batchConfig;
    @Autowired
    private PieceRepository pieceRepository;
    @Autowired
    private PieceService pieceService;
    @Autowired
    private DuplicateDetectionService duplicateDetectionService;
    @Autowired
    private AIResponseProcessor aiResponseProcessor;
    @Autowired
    @Qualifier("batchTaskExecutor")
    private Executor batchTaskExecutor;

    @Scheduled(fixedRate = 60000)
    public void processPieceBatch() {
        List<Piece> pendingPieces = findPendingPieces();

        // Filter out bank statements (process all EXCEPT bank)
        List<Piece> nonBankPieces = pendingPieces.stream()
                .filter(piece -> !"Relevés bancaires".equals(piece.getType()))
                .collect(Collectors.toList());

        if (nonBankPieces.isEmpty()) {
            log.info("⏭️ No pending non-bank pieces to process");
            return;
        }

        log.info("⭐️ Starting batch processing of {} non-bank pieces", nonBankPieces.size());
        processPiecesConcurrently(nonBankPieces);
        log.info("✅ Non-bank batch processing completed");
    }

    @Scheduled(fixedRate = 300000) // 300000 ms = 5 minutes
    public void processBankPieceBatch() {
        List<Piece> pendingPieces = findPendingPiecesForBank();

        // Filter only bank statements
        List<Piece> bankPieces = pendingPieces.stream()
                .filter(piece -> "Relevés bancaires".equals(piece.getType()))
                .collect(Collectors.toList());

        if (!bankPieces.isEmpty()) {
            log.info("🏦 Starting BANK batch processing of {} pieces", bankPieces.size());
            processPiecesConcurrently(bankPieces);
        } else {
            log.info("⏭️ No pending bank statements to process");
        }
    }

    private List<Piece> findPendingPiecesForBank() {
        // Get UPLOADED bank pieces first (priority for new pieces)
        List<Piece> uploadedPieces = pieceRepository
                .findTopNByStatusOrderByUploadDateAsc(PieceStatus.UPLOADED, Pageable.ofSize(batchConfig.getBatchSize()))
                .stream()
                .filter(piece -> !duplicateDetectionService.isDuplicate(piece))
                .filter(piece -> "Relevés bancaires".equals(piece.getType())) // Only bank statements
                .collect(Collectors.toList());

        // If we have UPLOADED pieces, use them and don't include PROCESSING pieces
        if (!uploadedPieces.isEmpty()) {
            return uploadedPieces;
        }

        // Only get PROCESSING pieces if no UPLOADED pieces found
        List<Piece> processingPieces = pieceRepository
                .findTopNByStatusOrderByUploadDateAsc(PieceStatus.PROCESSING, Pageable.ofSize(batchConfig.getBatchSize()))
                .stream()
                .filter(piece -> !duplicateDetectionService.isDuplicate(piece))
                .filter(piece -> "Relevés bancaires".equals(piece.getType())) // Only bank statements
                .collect(Collectors.toList());

        return processingPieces;
    }

    // scheduled method for bank statements (every 5 minutes)
    private List<Piece> findPendingPieces() {
        // Get UPLOADED pieces first (new pieces - priority)
        List<Piece> uploadedPieces = pieceRepository
                .findTopNByStatusOrderByUploadDateAsc(PieceStatus.UPLOADED, Pageable.ofSize(batchConfig.getBatchSize()))
                .stream()
                .filter(piece -> !duplicateDetectionService.isDuplicate(piece))
                .collect(Collectors.toList());

        // If we have UPLOADED pieces, process them immediately (1-minute cycle)
        if (!uploadedPieces.isEmpty()) {
            return uploadedPieces;
        }

        // Only get PROCESSING pieces if no UPLOADED pieces found
        List<Piece> processingPieces = pieceRepository
                .findTopNByStatusOrderByUploadDateAsc(PieceStatus.PROCESSING, Pageable.ofSize(batchConfig.getBatchSize()))
                .stream()
                .filter(piece -> !duplicateDetectionService.isDuplicate(piece))
                .collect(Collectors.toList());

        return processingPieces;
    }

    private void processPiecesConcurrently(List<Piece> pieces) {
        List<CompletableFuture<Void>> futures = pieces.stream()
                .map(this::processSinglePieceAsync)
                .collect(Collectors.toList());

        // Wait for all completions
        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]))
                .orTimeout(10, TimeUnit.MINUTES) // Add timeout
                .join();
    }

    /**
     * Runs on the bounded {@code batchTaskExecutor}. The previous {@code @Async} self-invocation bypassed the
     * Spring proxy and fell through to {@code CompletableFuture.runAsync} on the common pool, which on a
     * single-vCPU host spawns one unbounded thread per piece.
     */
    private CompletableFuture<Void> processSinglePieceAsync(Piece piece) {
        return CompletableFuture.runAsync(() -> processSinglePiece(piece), batchTaskExecutor);
    }

    private void processSinglePiece(Piece piece) {
        try {
            Long pieceId = Objects.requireNonNull(piece.getId(), "piece id required for batch processing");
            Piece currentPiece = pieceRepository.findById(pieceId).orElse(piece);

            if (shouldSkipProcessing(currentPiece)) {
                log.info("⏭️ Skipping piece {} - status: {}", currentPiece.getId(), currentPiece.getStatus());
                return;
            }
             // log.info("🔄 Processing piece {} - current status: {}", currentPiece.getId(), currentPiece.getStatus());
            // Process the piece through AI - use configurable retries
            aiResponseProcessor.processPieceWithRetry(currentPiece, 1);

            // ✅ CRITICAL FIX: Reload the piece after AI processing to get updated AI data
            Piece processedPiece = pieceRepository.findById(pieceId)
                    .orElseThrow(() -> new RuntimeException("Piece not found after processing: " + pieceId));

            log.info("✅ AI processing completed for piece {} - new status: {}, AI Amount: {}, AI Currency: {}",
                    processedPiece.getId(), processedPiece.getStatus(),
                    processedPiece.getAiAmount(), processedPiece.getAiCurrency());

            // ✅ CRITICAL FIX: Force WebSocket notification with the updated piece data
            notifyPiecesUpdate(processedPiece.getDossier().getId());

        } catch (Exception e) {
            log.error("❌ Failed to process piece {}: {}", piece.getId(), e.getMessage());
            rejectPiece(piece, "Processing failed: " + e.getMessage());
        }
    }

    private boolean shouldSkipProcessing(Piece piece) {
        boolean shouldSkip = piece.getStatus() == PieceStatus.PROCESSED ||
                piece.getStatus() == PieceStatus.DUPLICATE ||
                duplicateDetectionService.isDuplicate(piece);

        if (shouldSkip) {
            log.debug("⏭️ Skipping piece {} - Status: {}, IsDuplicate: {}",
                    piece.getId(), piece.getStatus(), duplicateDetectionService.isDuplicate(piece));
        }

        return shouldSkip;
    }

    private void rejectPiece(Piece piece, String reason) {
        log.error("❌ Rejecting piece {}: {}", piece.getId(), reason);
        Long pieceId = Objects.requireNonNull(piece.getId(), "piece id required");
        pieceService.updatePieceStatus(pieceId, PieceStatus.REJECTED.name(), reason);

        // ✅ Ensure notification is sent for rejected pieces too
        notifyPiecesUpdate(piece.getDossier().getId());
    }

    private void notifyPiecesUpdate(Long dossierId) {
        try {
            Long id = Objects.requireNonNull(dossierId, "dossierId");
            log.info("📢 Sending WebSocket notification for dossier {}", id);
            pieceService.notifyPiecesUpdate(id);
            log.info("✅ WebSocket notification sent for dossier {}", id);
        } catch (Exception e) {
            log.error("❌ Failed to notify WebSocket for dossier {}: {}", dossierId, e.getMessage());
        }
    }
}