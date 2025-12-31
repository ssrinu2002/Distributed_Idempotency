package com.example.idempotency.hazelcast;

import com.example.idempotency.core.IdempotencyException;
import com.example.idempotency.core.IdempotencyKey;
import com.example.idempotency.core.IdempotencyService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hazelcast.core.HazelcastInstance;
import com.hazelcast.map.IMap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;
import java.util.function.Supplier;

/**
 * Hazelcast-based implementation of IdempotencyService
 * Provides distributed idempotency guarantees using Hazelcast IMDG
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "idempotency.provider", havingValue = "hazelcast")
public class HazelcastIdempotencyService implements IdempotencyService {
    
    private static final String IDEMPOTENCY_MAP = "idempotency-map";
    private static final int MAX_LOCK_ATTEMPTS = 3;
    private static final Duration LOCK_RETRY_DELAY = Duration.ofMillis(100);
    
    private final HazelcastInstance hazelcastInstance;
    private final ObjectMapper objectMapper;
    
    @Override
    public <T> T executeIdempotent(String idempotencyKey,
                                   String requestHash,
                                   Supplier<T> operation,
                                   Duration ttl) throws IdempotencyException {
        
        IMap<String, IdempotencyKey> idempotencyMap = getIdempotencyMap();
        
        // Check if key already exists
        Optional<IdempotencyKey> existingKey = getIdempotencyKey(idempotencyKey);
        
        if (existingKey.isPresent()) {
            return handleExistingKey(existingKey.get(), requestHash);
        }
        
        // Acquire distributed lock
        if (!acquireLockWithRetry(idempotencyKey, ttl)) {
            throw new IdempotencyException(
                "Failed to acquire lock for idempotency key: " + idempotencyKey,
                IdempotencyException.IdempotencyErrorType.LOCK_TIMEOUT
            );
        }
        
        try {
            // Double-check after acquiring lock
            existingKey = getIdempotencyKey(idempotencyKey);
            if (existingKey.isPresent()) {
                return handleExistingKey(existingKey.get(), requestHash);
            }
            
            // Mark as processing
            IdempotencyKey processingKey = IdempotencyKey.builder()
                .key(idempotencyKey)
                .requestHash(requestHash)
                .status(IdempotencyKey.IdempotencyStatus.PROCESSING)
                .createdAt(Instant.now())
                .expiresAt(Instant.now().plus(ttl))
                .build();
            
            idempotencyMap.put(idempotencyKey, processingKey, ttl.toSeconds(), TimeUnit.SECONDS);
            
            try {
                // Execute the operation
                T result = operation.get();
                
                // Mark as completed
                IdempotencyKey completedKey = IdempotencyKey.builder()
                    .key(idempotencyKey)
                    .requestHash(requestHash)
                    .responseData(serializeResult(result))
                    .status(IdempotencyKey.IdempotencyStatus.COMPLETED)
                    .createdAt(processingKey.getCreatedAt())
                    .expiresAt(processingKey.getExpiresAt())
                    .build();
                
                idempotencyMap.put(idempotencyKey, completedKey, ttl.toSeconds(), TimeUnit.SECONDS);
                log.info("Successfully completed idempotent operation for key: {}", idempotencyKey);
                
                return result;
                
            } catch (Exception e) {
                // Mark as failed
                IdempotencyKey failedKey = IdempotencyKey.builder()
                    .key(idempotencyKey)
                    .requestHash(requestHash)
                    .status(IdempotencyKey.IdempotencyStatus.FAILED)
                    .errorMessage(e.getMessage())
                    .createdAt(processingKey.getCreatedAt())
                    .expiresAt(processingKey.getExpiresAt())
                    .build();
                
                idempotencyMap.put(idempotencyKey, failedKey, ttl.toSeconds(), TimeUnit.SECONDS);
                log.error("Operation failed for idempotency key: {}", idempotencyKey, e);
                
                throw e;
            }
        } finally {
            releaseLock(idempotencyKey);
        }
    }
    
    @Override
    public Optional<IdempotencyKey> getIdempotencyKey(String key) {
        try {
            IMap<String, IdempotencyKey> idempotencyMap = getIdempotencyMap();
            IdempotencyKey value = idempotencyMap.get(key);
            return Optional.ofNullable(value);
        } catch (Exception e) {
            log.error("Error retrieving idempotency key: {}", key, e);
            throw new IdempotencyException(
                "Failed to retrieve idempotency key",
                e,
                IdempotencyException.IdempotencyErrorType.STORAGE_ERROR
            );
        }
    }
    
    @Override
    public void removeIdempotencyKey(String key) {
        IMap<String, IdempotencyKey> idempotencyMap = getIdempotencyMap();
        idempotencyMap.delete(key);
        log.info("Removed idempotency key: {}", key);
    }
    
    @Override
    public boolean acquireLock(String key, Duration timeout) {
        Lock lock = hazelcastInstance.getCPSubsystem().getLock(key);
        try {
            return lock.tryLock(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
    
    @Override
    public void releaseLock(String key) {
        Lock lock = hazelcastInstance.getCPSubsystem().getLock(key);
        try {
            lock.unlock();
        } catch (IllegalMonitorStateException e) {
            log.warn("Lock was not held when trying to release: {}", key);
        }
    }
    
    private boolean acquireLockWithRetry(String key, Duration timeout) {
        for (int attempt = 0; attempt < MAX_LOCK_ATTEMPTS; attempt++) {
            if (acquireLock(key, timeout)) {
                return true;
            }
            
            if (attempt < MAX_LOCK_ATTEMPTS - 1) {
                try {
                    Thread.sleep(LOCK_RETRY_DELAY.toMillis());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }
        }
        return false;
    }
    
    private <T> T handleExistingKey(IdempotencyKey existingKey, String requestHash) {
        // Validate request hash matches
        if (!existingKey.getRequestHash().equals(requestHash)) {
            throw new IdempotencyException(
                "Request hash mismatch for idempotency key: " + existingKey.getKey(),
                IdempotencyException.IdempotencyErrorType.REQUEST_MISMATCH
            );
        }
        
        switch (existingKey.getStatus()) {
            case PROCESSING:
                throw new IdempotencyException(
                    "Request is still being processed",
                    IdempotencyException.IdempotencyErrorType.PROCESSING_IN_PROGRESS
                );
                
            case COMPLETED:
                log.info("Returning cached result for idempotency key: {}", existingKey.getKey());
                return deserializeResult(existingKey.getResponseData());
                
            case FAILED:
                throw new IdempotencyException(
                    "Previous request failed: " + existingKey.getErrorMessage(),
                    IdempotencyException.IdempotencyErrorType.STORAGE_ERROR
                );
                
            default:
                throw new IdempotencyException(
                    "Unknown idempotency status",
                    IdempotencyException.IdempotencyErrorType.STORAGE_ERROR
                );
        }
    }
    
    private IMap<String, IdempotencyKey> getIdempotencyMap() {
        return hazelcastInstance.getMap(IDEMPOTENCY_MAP);
    }
    
    private <T> String serializeResult(T result) {
        try {
            return objectMapper.writeValueAsString(result);
        } catch (JsonProcessingException e) {
            log.error("Error serializing result", e);
            return null;
        }
    }
    
    @SuppressWarnings("unchecked")
    private <T> T deserializeResult(String responseData) {
        try {
            return (T) objectMapper.readValue(responseData, Object.class);
        } catch (JsonProcessingException e) {
            log.error("Error deserializing result", e);
            return null;
        }
    }
}
