package com.example.idempotency;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Main application class for Distributed Idempotency Framework
 */
@SpringBootApplication
public class IdempotencyApplication {
    
    public static void main(String[] args) {
        SpringApplication.run(IdempotencyApplication.class, args);
    }
}
