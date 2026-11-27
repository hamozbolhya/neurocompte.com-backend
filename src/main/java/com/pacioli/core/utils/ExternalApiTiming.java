package com.pacioli.core.utils;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClientResponseException;

import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/** Measures HTTP calls through response reading, excluding subsequent business processing. */
@Slf4j
public final class ExternalApiTiming {

    private ExternalApiTiming() {
    }

    public static <T> ResponseEntity<T> measure(String operation, Supplier<ResponseEntity<T>> call) {
        long startedAt = System.nanoTime();
        try {
            ResponseEntity<T> response = call.get();
            logResponse(operation, startedAt, response.getStatusCode().value());
            return response;
        } catch (RuntimeException e) {
            Integer status = e instanceof RestClientResponseException responseException
                    ? responseException.getStatusCode().value() : null;
            logFailure(operation, startedAt, status, e);
            throw e;
        }
    }

    public static void logResponse(String operation, long startedAt, int status) {
        long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
        if (status >= 400) {
            log.warn("External API operation={} status={} duration_ms={}", operation, status, durationMs);
        } else {
            log.info("External API operation={} status={} duration_ms={}", operation, status, durationMs);
        }
    }

    public static void logFailure(String operation, long startedAt, Integer status, Exception error) {
        // Log only the exception type: messages and URLs can contain credentials.
        log.warn("External API operation={} status={} duration_ms={} error={}",
                operation, status != null ? status : "NO_RESPONSE",
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt), error.getClass().getSimpleName());
    }
}
