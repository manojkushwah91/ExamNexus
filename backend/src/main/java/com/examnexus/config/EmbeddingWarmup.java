package com.examnexus.config;

import dev.langchain4j.model.embedding.EmbeddingModel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@RequiredArgsConstructor
public class EmbeddingWarmup implements ApplicationRunner {

    private final EmbeddingModel embeddingModel;

    @Override
    public void run(ApplicationArguments args) {
        long start = System.currentTimeMillis();
        embeddingModel.embed("warmup");
        log.info("Embedding model warmed up in {} ms", System.currentTimeMillis() - start);
    }
}
