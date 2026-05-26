package com.examnexus.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;

@Service
@Slf4j
@RequiredArgsConstructor
public class DocumentIngestionService {

    private final VectorStoreService vectorStoreService;
    private final UploadStatusService uploadStatusService;

    /**
     * Ingest PDF document asynchronously from pre-read bytes.
     */
    @Async("taskExecutor")
    public CompletableFuture<String> ingestPdfDocumentAsync(byte[] pdfBytes, String filename) {
        try {
            String result = ingestPdfDocument(pdfBytes, filename);
            uploadStatusService.markCompleted(filename, result);
            return CompletableFuture.completedFuture(result);
        } catch (Exception e) {
            log.error("Error in async PDF ingestion: {}", e.getMessage(), e);
            uploadStatusService.markFailed(filename, e.getMessage());
            return CompletableFuture.failedFuture(e);
        }
    }

    /**
     * Ingest PDF document synchronously
     */
    public String ingestPdfDocument(MultipartFile file) throws IOException {
        return ingestPdfDocument(file.getBytes(), file.getOriginalFilename());
    }

    public String ingestPdfDocument(byte[] pdfBytes, String filename) throws IOException {
        long startTime = System.currentTimeMillis();
        log.info("Starting ingestion of PDF file: {}", filename);
        log.debug("File size: {} bytes", pdfBytes.length);

        String text = extractTextFromPdf(pdfBytes);
        log.info("Extracted {} characters from PDF (took {} ms)", text.length(),
                System.currentTimeMillis() - startTime);

        if (text.trim().isEmpty()) {
            throw new IllegalStateException("No text content could be extracted from the PDF file");
        }

        String result = vectorStoreService.ingestDocument(text, filename);

        log.info("Total ingestion time: {} ms", System.currentTimeMillis() - startTime);
        return result;
    }

    private String extractTextFromPdf(byte[] pdfBytes) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            PDFTextStripper textStripper = new PDFTextStripper();
            textStripper.setSortByPosition(false);
            return textStripper.getText(document);
        }
    }

    /**
     * Clear all documents from vector store
     */
    public void clearVectorStore() {
        log.info("Clearing all documents from vector store");
        vectorStoreService.clearAll();
        log.info("Vector store cleared successfully");
    }
}
