package com.example.idempotency.redis;

import com.example.idempotency.core.IdempotencyException;
import com.example.idempotency.core.IdempotencyKey;
import com.example.idempotency.core.IdempotencyService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Redis-based implementation of IdempotencyService
 * Provides distributed idempotency guarantees using Redis
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RedisIdempotencyService implements IdempotencyService {
    
    private static final String IDEMPOTENCY_PREFIX = "idempotency:";
    private static final String LOCK_PREFIX = "lock:";
    private static final int MAX_LOCK_ATTEMPTS = 3;
    private static final Duration LOCK_RETRY_DELAY = Duration.ofMillis(100);
    
    private final RedisTemplate<String, Object> redisTemplate;
    private final ObjectMapper objectMapper;
    
    @Override
    public <T> T executeIdempotent(String idempotencyKey, 
                                   String requestHash, 
                                   Supplier<T> operation, 
                                   Duration ttl) throws IdempotencyException {
        
        String key = IDEMPOTENCY_PREFIX + idempotencyKey;
        
        // Check if key already exists
        Optional<IdempotencyKey> existingKey = getIdempotencyKey(idempotencyKey);
        
        if (existingKey.isPresent()) {
            return handleExistingKey(existingKey.get(), requestHash);
        }
        
        // Acquire lock to prevent concurrent processing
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
            
            saveIdempotencyKey(key, processingKey, ttl);
            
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
                
                saveIdempotencyKey(key, completedKey, ttl);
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
                
                saveIdempotencyKey(key, failedKey, ttl);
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
            String redisKey = IDEMPOTENCY_PREFIX + key;
            Object value = redisTemplate.opsForValue().get(redisKey);
            
            if (value == null) {
                return Optional.empty();
            }
            
            IdempotencyKey idempotencyKey = objectMapper.convertValue(value, IdempotencyKey.class);
            return Optional.of(idempotencyKey);
            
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
        String redisKey = IDEMPOTENCY_PREFIX + key;
        redisTemplate.delete(redisKey);
        log.info("Removed idempotency key: {}", key);
    }
    
    @Override
    public boolean acquireLock(String key, Duration timeout) {
        String lockKey = LOCK_PREFIX + key;
        String lockValue = UUID.randomUUID().toString();
        
        Boolean acquired = redisTemplate.opsForValue()
            .setIfAbsent(lockKey, lockValue, timeout.toMillis(), TimeUnit.MILLISECONDS);
        
        return Boolean.TRUE.equals(acquired);
    }
    
    @Override
    public void releaseLock(String key) {
        String lockKey = LOCK_PREFIX + key;
        redisTemplate.delete(lockKey);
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
    
    private void saveIdempotencyKey(String key, IdempotencyKey idempotencyKey, Duration ttl) {
        try {
            redisTemplate.opsForValue().set(key, idempotencyKey, ttl.toMillis(), TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            log.error("Error saving idempotency key: {}", key, e);
            throw new IdempotencyException(
                "Failed to save idempotency key",
                e,
                IdempotencyException.IdempotencyErrorType.STORAGE_ERROR
            );
        }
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
