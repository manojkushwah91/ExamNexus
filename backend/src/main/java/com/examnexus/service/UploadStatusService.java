package com.examnexus.service;

import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class UploadStatusService {

    public enum Status {
        PROCESSING,
        COMPLETED,
        FAILED
    }

    public record UploadStatus(String filename, Status status, String message) {}

    private final Map<String, UploadStatus> statuses = new ConcurrentHashMap<>();

    public void markProcessing(String filename) {
        statuses.put(filename, new UploadStatus(filename, Status.PROCESSING, "Processing document"));
    }

    public void markCompleted(String filename, String message) {
        statuses.put(filename, new UploadStatus(filename, Status.COMPLETED, message));
    }

    public void markFailed(String filename, String message) {
        statuses.put(filename, new UploadStatus(filename, Status.FAILED, message));
    }

    public UploadStatus getStatus(String filename) {
        return statuses.get(filename);
    }
}
