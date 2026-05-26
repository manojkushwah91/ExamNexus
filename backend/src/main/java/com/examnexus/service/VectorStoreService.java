package com.examnexus.service;

import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.DocumentSplitter;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingSearchResult;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.EmbeddingStoreIngestor;
import dev.langchain4j.store.embedding.filter.MetadataFilterBuilder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
@Slf4j
@RequiredArgsConstructor
public class VectorStoreService {

    private final EmbeddingModel embeddingModel;
    private final EmbeddingStore<TextSegment> embeddingStore;

    @Value("${app.embedding.chunk-size:300}")
    private int chunkSize;

    @Value("${app.embedding.chunk-overlap:40}")
    private int chunkOverlap;

    @Value("${app.embedding.max-results:5}")
    private int maxResults;

    @Value("${app.embedding.min-score:0.0}")
    private double minScore;

    private final Map<String, DocumentMetadata> documentMetadata = new ConcurrentHashMap<>();

    public record DocumentMetadata(String filename, int totalChunks, long timestamp) {}

    public String ingestDocument(String text, String filename) {
        long startTime = System.currentTimeMillis();
        log.info("Starting ingestion of document: {}", filename);

        try {
            if (documentMetadata.containsKey(filename)) {
                log.warn("Document {} already exists, clearing old version", filename);
                clearDocument(filename);
            }

            Document document = Document.from(text);

            DocumentSplitter splitter = DocumentSplitters.recursive(chunkSize, chunkOverlap);
            List<TextSegment> segments = splitter.split(document);

            log.info("Split document into {} chunks (took {} ms)", segments.size(),
                    System.currentTimeMillis() - startTime);

            if (segments.isEmpty()) {
                throw new IllegalStateException("No segments generated from document");
            }

            String documentId = filename + "_" + System.currentTimeMillis();
            for (int i = 0; i < segments.size(); i++) {
                TextSegment segment = segments.get(i);
                segment.metadata().put("source", filename);
                segment.metadata().put("document_id", documentId);
                segment.metadata().put("chunk_index", String.valueOf(i));
                segment.metadata().put("total_chunks", String.valueOf(segments.size()));
                segment.metadata().put("timestamp", String.valueOf(System.currentTimeMillis()));
            }

            EmbeddingStoreIngestor ingestor = EmbeddingStoreIngestor.builder()
                    .embeddingModel(embeddingModel)
                    .embeddingStore(embeddingStore)
                    .build();

            long embeddingStartTime = System.currentTimeMillis();
            List<Document> documents = new ArrayList<>();
            for (TextSegment segment : segments) {
                documents.add(Document.from(segment.text(), segment.metadata()));
            }
            ingestor.ingest(documents);
            long embeddingTime = System.currentTimeMillis() - embeddingStartTime;

            documentMetadata.put(filename, new DocumentMetadata(filename, segments.size(), System.currentTimeMillis()));

            long totalTime = System.currentTimeMillis() - startTime;
            log.info("Successfully ingested {} chunks in {} ms (embedding: {} ms)",
                    segments.size(), totalTime, embeddingTime);

            return String.format("Successfully ingested '%s' into %d chunks in %.2f seconds",
                    filename, segments.size(), totalTime / 1000.0);

        } catch (Exception e) {
            log.error("Error ingesting document: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to ingest document: " + e.getMessage(), e);
        }
    }

    private void clearDocument(String filename) {
        try {
            embeddingStore.removeAll(
                    MetadataFilterBuilder.metadataKey("source").isEqualTo(filename)
            );
            documentMetadata.remove(filename);
            log.info("Cleared document: {}", filename);
        } catch (Exception e) {
            log.error("Error clearing document {}: {}", filename, e.getMessage());
        }
    }

    public List<TextSegment> search(String query) {
        try {
            Embedding queryEmbedding = embeddingModel.embed(query).content();

            EmbeddingSearchRequest request = EmbeddingSearchRequest.builder()
                    .queryEmbedding(queryEmbedding)
                    .maxResults(maxResults)
                    .minScore(minScore)
                    .build();

            EmbeddingSearchResult<TextSegment> result = embeddingStore.search(request);

            List<TextSegment> segments = new ArrayList<>();
            for (EmbeddingMatch<TextSegment> match : result.matches()) {
                if (match.embedded() != null) {
                    TextSegment segment = match.embedded();
                    log.debug("Retrieved segment (score={}): '{}'", match.score(), segment.text());
                    segments.add(segment);
                }
            }

            log.info("Found {} relevant segments for query (min score: {})", segments.size(), minScore);
            return segments;

        } catch (Exception e) {
            log.error("Error searching vector store: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to search vector store: " + e.getMessage(), e);
        }
    }

    public void clearAll() {
        log.info("Clearing all documents from vector store");
        embeddingStore.removeAll();
        documentMetadata.clear();
        log.info("Vector store cleared successfully");
    }

    public DocumentMetadata getDocumentMetadata(String filename) {
        return documentMetadata.get(filename);
    }

    public Map<String, DocumentMetadata> getAllDocumentMetadata() {
        return new ConcurrentHashMap<>(documentMetadata);
    }
}
