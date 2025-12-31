package com.example.idempotency.core;

/**
 * Exception thrown when idempotency violations occur
 */
public class IdempotencyException extends RuntimeException {
    
    private final IdempotencyErrorType errorType;
    
    public IdempotencyException(String message, IdempotencyErrorType errorType) {
        super(message);
        this.errorType = errorType;
    }
    
    public IdempotencyException(String message, Throwable cause, IdempotencyErrorType errorType) {
        super(message, cause);
        this.errorType = errorType;
    }
    
    public IdempotencyErrorType getErrorType() {
        return errorType;
    }
    
    public enum IdempotencyErrorType {
        REQUEST_MISMATCH,
        PROCESSING_IN_PROGRESS,
        STORAGE_ERROR,
        LOCK_TIMEOUT
    }
}
