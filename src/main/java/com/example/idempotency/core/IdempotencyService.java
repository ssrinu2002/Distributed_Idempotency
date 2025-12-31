package com.example.idempotency.core;

import java.time.Duration;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Core interface for idempotency service
 */
public interface IdempotencyService {
    
    /**
     * Execute an operation with idempotency guarantee
     * 
     * @param idempotencyKey unique key for the operation
     * @param requestHash hash of the request body for validation
     * @param operation the operation to execute
     * @param ttl time-to-live for the idempotency key
     * @return result of the operation
     * @throws IdempotencyException if request mismatch detected
     */
    <T> T executeIdempotent(String idempotencyKey, 
                           String requestHash, 
                           Supplier<T> operation, 
                           Duration ttl) throws IdempotencyException;
    
    /**
     * Check if an idempotency key exists
     * 
     * @param key the idempotency key
     * @return Optional containing the IdempotencyKey if exists
     */
    Optional<IdempotencyKey> getIdempotencyKey(String key);
    
    /**
     * Manually remove an idempotency key
     * 
     * @param key the idempotency key to remove
     */
    void removeIdempotencyKey(String key);
    
    /**
     * Acquire a distributed lock for processing
     * 
     * @param key the lock key
     * @param timeout lock timeout
     * @return true if lock acquired
     */
    boolean acquireLock(String key, Duration timeout);
    
    /**
     * Release a distributed lock
     * 
     * @param key the lock key
     */
    void releaseLock(String key);
}
