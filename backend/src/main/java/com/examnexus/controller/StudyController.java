package com.examnexus.controller;

import com.examnexus.service.DocumentIngestionService;
import com.examnexus.service.StudyChatService;
import com.examnexus.service.UploadStatusService;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@RestController
@RequestMapping("/api")
@Slf4j
@RequiredArgsConstructor
@CrossOrigin(origins = "*", maxAge = 3600)
public class StudyController {

    private final DocumentIngestionService documentIngestionService;
    private final StudyChatService studyChatService;
    private final UploadStatusService uploadStatusService;
    private final ExecutorService executorService = Executors.newCachedThreadPool();

    @PostMapping("/documents/upload")
    public ResponseEntity<Map<String, String>> uploadDocument(@RequestParam("file") MultipartFile file) {
        try {
            log.info("Received file upload request: {}", file.getOriginalFilename());
            log.debug("File size: {} bytes, Content type: {}", file.getSize(), file.getContentType());

            if (file.isEmpty()) {
                log.warn("Upload attempt with empty file");
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "File is empty"));
            }

            String contentType = file.getContentType();
            if (contentType == null || !contentType.equals("application/pdf")) {
                log.warn("Upload attempt with invalid content type: {}", contentType);
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Only PDF files are supported"));
            }

            String filename = file.getOriginalFilename() != null ? file.getOriginalFilename() : "document.pdf";
            byte[] pdfBytes = file.getBytes();

            uploadStatusService.markProcessing(filename);
            documentIngestionService.ingestPdfDocumentAsync(pdfBytes, filename);

            return ResponseEntity.accepted()
                    .body(Map.of(
                            "message", "Document upload accepted, processing in background",
                            "filename", filename
                    ));

        } catch (Exception e) {
            log.error("Unexpected error during document upload: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "An unexpected error occurred: " + e.getMessage()));
        }
    }

    @GetMapping("/documents/upload/status/{filename}")
    public ResponseEntity<Map<String, String>> uploadStatus(@PathVariable String filename) {
        UploadStatusService.UploadStatus status = uploadStatusService.getStatus(filename);
        if (status == null) {
            return ResponseEntity.ok(Map.of(
                    "status", "unknown",
                    "filename", filename
            ));
        }
        return ResponseEntity.ok(Map.of(
                "status", status.status().name().toLowerCase(),
                "filename", filename,
                "message", status.message() != null ? status.message() : ""
        ));
    }

    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chatStream(@RequestBody Map<String, String> request) {
        log.info("Received streaming chat request: {}", request.get("question"));

        String question = request.get("question");
        if (question == null || question.trim().isEmpty()) {
            throw new IllegalArgumentException("Question cannot be empty");
        }

        SseEmitter emitter = new SseEmitter(120000L);

        executorService.execute(() -> {
            try {
                StreamingChatResponseHandler handler = new StreamingChatResponseHandler() {
                    @Override
                    public void onPartialResponse(String partialResponse) {
                        try {
                            log.info("RAW LLM CHUNK (length: {}): '{}'", partialResponse.length(), partialResponse.replace("\n", "\\n").replace("\r", "\\r").replace(" ", "·"));
                            emitter.send(SseEmitter.event()
                                    .name("message")
                                    .data(partialResponse));
                        } catch (IOException e) {
                            log.error("Error sending SSE event: {}", e.getMessage(), e);
                            emitter.completeWithError(e);
                        }
                    }

                    @Override
                    public void onCompleteResponse(ChatResponse completeResponse) {
                        try {
                            emitter.send(SseEmitter.event().name("done").data("[DONE]"));
                        } catch (IOException e) {
                            log.warn("Error sending done event: {}", e.getMessage());
                        }
                        emitter.complete();
                    }

                    @Override
                    public void onError(Throwable error) {
                        log.error("Error in streaming response: {}", error.getMessage(), error);
                        emitter.completeWithError(error);
                    }
                };

                studyChatService.chatStream(question, handler);

            } catch (Exception e) {
                log.error("Error processing streaming chat: {}", e.getMessage(), e);
                emitter.completeWithError(e);
            }
        });

        return emitter;
    }

    @PostMapping("/chat")
    public ResponseEntity<Map<String, String>> chat(@RequestBody Map<String, String> request) {
        try {
            log.info("Received chat request: {}", request.get("question"));

            String question = request.get("question");
            if (question == null || question.trim().isEmpty()) {
                log.warn("Chat request with empty question");
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Question cannot be empty"));
            }

            String response = studyChatService.chat(question);

            log.info("Chat response generated successfully (length: {})", response.length());
            return ResponseEntity.ok()
                    .body(Map.of(
                            "answer", response,
                            "question", question
                    ));

        } catch (Exception e) {
            log.error("Unexpected error processing chat request: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "An unexpected error occurred: " + e.getMessage()));
        }
    }

    @DeleteMapping("/documents/clear")
    public ResponseEntity<Map<String, String>> clearDocuments() {
        try {
            log.info("Received request to clear all documents");
            documentIngestionService.clearVectorStore();
            log.info("All documents cleared successfully");

            return ResponseEntity.ok()
                    .body(Map.of("message", "All documents cleared successfully"));

        } catch (Exception e) {
            log.error("Unexpected error clearing documents: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "An unexpected error occurred: " + e.getMessage()));
        }
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        log.debug("Health check requested");
        return ResponseEntity.ok()
                .body(Map.of("status", "UP", "service", "ExamNexus API"));
    }
}
