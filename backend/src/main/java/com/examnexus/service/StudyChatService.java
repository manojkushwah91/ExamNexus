package com.examnexus.service;

import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.chat.StreamingChatLanguageModel;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@Slf4j
@RequiredArgsConstructor
public class StudyChatService {

    private static final String SYSTEM_PROMPT = """
            You are a study assistant. Answer using only the context below.
            If the answer is not in the context, say it is not in the uploaded materials.
            Be concise. Cite the source filename when relevant.
            
            Format answers clearly using markdown:
            - Use headings (##, ###) for main topics
            - Use bullet points for lists of items
            - Use numbered lists (1., 2., 3.) for sequential information
            - Use **bold** for emphasis on important terms
            - Use proper spacing between paragraphs and sections
            - Use code blocks for code examples
            """;

    private final ChatLanguageModel chatLanguageModel;
    private final StreamingChatLanguageModel streamingChatLanguageModel;
    private final VectorStoreService vectorStoreService;

    @Value("${app.embedding.max-chunk-chars:1200}")
    private int maxChunkChars;

    public void chatStream(String userQuestion, StreamingChatResponseHandler handler) {
        log.info("Processing streaming chat request: {}", userQuestion);

        try {
            long ragStart = System.currentTimeMillis();
            List<TextSegment> relevantSegments = vectorStoreService.search(userQuestion);
            String context = buildContextStringFromSegments(relevantSegments);
            log.info("RAG prep took {} ms ({} segments, {} chars)",
                    System.currentTimeMillis() - ragStart, relevantSegments.size(), context.length());

            String fullPrompt = buildPrompt(userQuestion, context);
            log.debug("Full prompt being sent to LLM: {}", fullPrompt);
            streamingChatLanguageModel.chat(List.of((ChatMessage) new UserMessage(fullPrompt)), handler);

        } catch (Exception e) {
            log.error("Error processing streaming chat request: {}", e.getMessage(), e);
            handler.onError(e);
        }
    }

    public String chat(String userQuestion) {
        log.info("Processing chat request: {}", userQuestion);

        try {
            long ragStart = System.currentTimeMillis();
            List<TextSegment> relevantSegments = vectorStoreService.search(userQuestion);
            String context = buildContextStringFromSegments(relevantSegments);
            log.info("RAG prep took {} ms ({} segments, {} chars)",
                    System.currentTimeMillis() - ragStart, relevantSegments.size(), context.length());

            String fullPrompt = buildPrompt(userQuestion, context);
            ChatResponse response = chatLanguageModel.chat(new UserMessage(fullPrompt));

            String content = response.aiMessage().text();
            if (content == null || content.trim().isEmpty()) {
                return "I couldn't generate a response. Please try again.";
            }

            return content;

        } catch (Exception e) {
            log.error("Error processing chat request: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to process chat request: " + e.getMessage(), e);
        }
    }

    private String buildPrompt(String userQuestion, String context) {
        if (context.isEmpty()) {
            return SYSTEM_PROMPT + "\n\nQuestion: " + userQuestion;
        }
        return SYSTEM_PROMPT + "\n\nContext:\n" + context + "\n\nQuestion: " + userQuestion;
    }

    private String buildContextStringFromSegments(List<TextSegment> segments) {
        if (segments == null || segments.isEmpty()) {
            return "";
        }

        StringBuilder context = new StringBuilder();
        for (int i = 0; i < segments.size(); i++) {
            TextSegment segment = segments.get(i);
            String text = segment.text();
            if (text == null || text.isBlank()) {
                continue;
            }
            if (text.length() > maxChunkChars) {
                text = text.substring(0, maxChunkChars) + "...";
            }
            String source = segment.metadata().getString("source");
            context.append("--- Chunk ").append(i + 1);
            if (source != null) {
                context.append(" (").append(source).append(")");
            }
            context.append(" ---\n").append(text).append("\n\n");
        }

        return context.toString();
    }
}
