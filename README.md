# Distributed Idempotency Framework

A comprehensive Spring Boot application demonstrating the **Distributed Idempotency Pattern** for handling duplicate payment and order requests in distributed systems.

## 🎯 Features

- **Idempotency Pattern Implementation**: Prevent duplicate processing of critical operations
- **Multiple Cache Providers**: Redis and Hazelcast implementations
- **Distributed Locking**: Prevent concurrent processing with distributed locks
- **Request Validation**: Hash-based request body validation
- **Comprehensive Testing**: Integration tests using Testcontainers
- **Real-world Examples**: Payment and order processing services

## 🏗️ Architecture

### Core Components

1. **IdempotencyService Interface**: Core abstraction for idempotency operations
2. **RedisIdempotencyService**: Redis-based implementation with distributed caching
3. **HazelcastIdempotencyService**: Hazelcast IMDG-based implementation
4. **PaymentService**: Demonstrates payment processing with idempotency
5. **OrderService**: Demonstrates order creation with idempotency

### Key Concepts

- **Idempotency Key**: Unique identifier for each operation (typically UUID)
- **Request Hash**: SHA-256 hash of request body for validation
- **Distributed Lock**: Prevents concurrent processing of same operation
- **TTL (Time-To-Live)**: Automatic expiration of idempotency keys

## 🚀 Getting Started

### Prerequisites

- Java 17 or higher
- Maven 3.8+
- Docker (for running Redis locally or for tests)
- IDE (IntelliJ IDEA, VS Code, or Eclipse)

### Installation

1. **Clone the repository**
   ```bash
   cd c:\Temp\Practice\Distributed_Idempotency
   ```

2. **Start Redis using Docker**
   ```bash
   docker run -d -p 6379:6379 --name redis redis:7-alpine
   ```

3. **Build the project**
   ```bash
   mvn clean install
   ```

4. **Run the application**
   ```bash
   mvn spring-boot:run
   ```

The application will start on `http://localhost:8080`

## 📝 API Usage

### Process Payment

**Endpoint**: `POST /api/payments`

**Headers**:
- `Idempotency-Key`: Unique UUID for this request
- `Content-Type`: application/json

**Request Body**:
```json
{
  "orderId": "ORDER-12345",
  "userId": "USER-001",
  "amount": 99.99,
  "currency": "USD",
  "paymentMethod": "CREDIT_CARD"
}
```

**Example with curl**:
```bash
curl -X POST http://localhost:8080/api/payments \
  -H "Idempotency-Key: 550e8400-e29b-41d4-a716-446655440000" \
  -H "Content-Type: application/json" \
  -d '{
    "orderId": "ORDER-12345",
    "userId": "USER-001",
    "amount": 99.99,
    "currency": "USD",
    "paymentMethod": "CREDIT_CARD"
  }'
```

**Response**:
```json
{
  "transactionId": "TXN-abc123",
  "orderId": "ORDER-12345",
  "status": "SUCCESS",
  "amount": 99.99,
  "currency": "USD",
  "processedAt": "2025-12-30T10:15:30Z",
  "message": "Payment processed successfully"
}
```

### Create Order

**Endpoint**: `POST /api/orders`

**Headers**:
- `Idempotency-Key`: Unique UUID for this request
- `Content-Type`: application/json

**Request Body**:
```json
{
  "userId": "USER-001",
  "shippingAddress": "123 Main St, City, State 12345",
  "items": [
    {
      "productId": "PROD-001",
      "productName": "Widget",
      "quantity": 2,
      "unitPrice": 25.00
    },
    {
      "productId": "PROD-002",
      "productName": "Gadget",
      "quantity": 1,
      "unitPrice": 50.00
    }
  ]
}
```

**Example with curl**:
```bash
curl -X POST http://localhost:8080/api/orders \
  -H "Idempotency-Key: 650e8400-e29b-41d4-a716-446655440001" \
  -H "Content-Type: application/json" \
  -d '{
    "userId": "USER-001",
    "shippingAddress": "123 Main St, City, State 12345",
    "items": [
      {
        "productId": "PROD-001",
        "productName": "Widget",
        "quantity": 2,
        "unitPrice": 25.00
      }
    ]
  }'
```

## 🧪 Running Tests

### Run all tests
```bash
mvn test
```

### Run specific test class
```bash
mvn test -Dtest=RedisIdempotencyServiceTest
```

### Run with Testcontainers
Tests automatically start Redis container using Testcontainers. Ensure Docker is running.

## 🔧 Configuration

### Switch to Hazelcast

Edit `application.properties`:
```properties
idempotency.provider=hazelcast
```

### Redis Configuration

```properties
spring.data.redis.host=localhost
spring.data.redis.port=6379
spring.data.redis.timeout=2000ms
```

### Hazelcast Configuration

Hazelcast configuration is in `HazelcastConfig.java`:
- Cluster name: `idempotency-cluster`
- Default TTL: 24 hours
- Backup count: 1

## 📊 How It Works

### Idempotency Flow

1. **Client sends request** with unique `Idempotency-Key` header
2. **Service checks cache** for existing key
3. **If key exists**:
   - Validate request hash matches
   - Return cached response (no re-execution)
4. **If key doesn't exist**:
   - Acquire distributed lock
   - Mark as PROCESSING
   - Execute business logic
   - Save result with COMPLETED status
   - Release lock
5. **Subsequent requests** with same key return cached result

### Concurrency Control

- **Distributed locks** prevent multiple nodes from processing same request
- **Lock retry mechanism** handles transient failures
- **Timeout configuration** prevents deadlocks

### Request Validation

- **SHA-256 hashing** of request body
- **Hash comparison** detects request body changes
- **Conflict detection** returns 409 status for mismatches

## 🧩 Project Structure

```
src/
├── main/
│   ├── java/com/example/idempotency/
│   │   ├── config/           # Redis & Hazelcast configuration
│   │   ├── controller/       # REST controllers
│   │   ├── core/            # Core idempotency interfaces
│   │   ├── domain/          # Domain models (Request/Response)
│   │   ├── hazelcast/       # Hazelcast implementation
│   │   ├── redis/           # Redis implementation
│   │   └── service/         # Business services
│   └── resources/
│       └── application.properties
└── test/
    ├── java/com/example/idempotency/
    │   ├── redis/           # Redis integration tests
    │   └── service/         # Service tests
    └── resources/
        └── application.properties
```

## 🎓 Learning Objectives

This project demonstrates:

1. **Distributed Systems Patterns**: Idempotency, distributed locking, caching
2. **Concurrency Control**: Handling concurrent requests safely
3. **Integration Testing**: Testcontainers for realistic testing
4. **Spring Boot Best Practices**: Configuration, dependency injection, REST APIs
5. **Cache Strategies**: Redis vs Hazelcast trade-offs

## 🔍 Key Classes

- **IdempotencyService**: Core interface for idempotency operations
- **RedisIdempotencyService**: Production-ready Redis implementation
- **PaymentService**: Example payment processing with idempotency
- **OrderService**: Example order creation with idempotency
- **RedisIdempotencyServiceTest**: Comprehensive integration tests

## 🐛 Error Handling

The framework handles several error scenarios:

- **REQUEST_MISMATCH**: Different request body with same key (409 Conflict)
- **PROCESSING_IN_PROGRESS**: Request still being processed (202 Accepted)
- **LOCK_TIMEOUT**: Failed to acquire distributed lock (500)
- **STORAGE_ERROR**: Cache/storage failures (500)

## 📚 Additional Resources

- [Idempotency Pattern](https://en.wikipedia.org/wiki/Idempotence)
- [Redis Documentation](https://redis.io/docs/)
- [Hazelcast Documentation](https://docs.hazelcast.com/)
- [Testcontainers](https://www.testcontainers.org/)

## 🤝 Contributing

This is a practice/learning project. Feel free to experiment and extend:

- Add more cache providers (Memcached, Caffeine)
- Implement async processing
- Add metrics and monitoring
- Implement replay attack prevention
- Add circuit breaker pattern

## 📄 License

This project is for educational purposes.

## ✨ Credits

Built to demonstrate distributed systems patterns and best practices with Spring Boot and Java 17.
