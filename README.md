# Redis OTP Authentication System

A production-ready **Spring Boot 3.2.5** application demonstrating passwordless authentication using **One-Time Passwords (OTP)** stored in **Redis** with automatic TTL expiration, backed by **MySQL** for persistent user data.

> **Ports:** API **8084**, MySQL host **3312**, Redis host **6380** — see [MASTER_PORTS.md](../MASTER_PORTS.md).

---

## Table of Contents

- [Overview](#overview)
- [Why Redis for OTP?](#why-redis-for-otp)
- [OTP Flow Diagram](#otp-flow-diagram)
- [TTL Explanation](#ttl-explanation)
- [Tech Stack](#tech-stack)
- [Folder Structure](#folder-structure)
- [Prerequisites](#prerequisites)
- [Quick Start with Docker](#quick-start-with-docker)
- [Local Development Setup](#local-development-setup)
- [Redis Configuration](#redis-configuration)
- [API Endpoints](#api-endpoints)
- [Testing Guide](#testing-guide)
- [Future Improvements](#future-improvements)

---

## Overview

This system implements a complete OTP-based registration and login flow:

1. User submits registration or login request
2. Server generates a 6-digit OTP and stores it in Redis with a TTL
3. OTP is delivered (logged to console in dev mode)
4. User submits OTP for verification
5. On success, user is registered (MySQL) or receives a session token (Redis)

---

## Why Redis for OTP?

Redis is ideal for OTP storage because:

| Feature | Benefit |
|---------|---------|
| **In-memory speed** | Sub-millisecond read/write for high-throughput OTP verification |
| **Built-in TTL** | Keys auto-expire — no manual cleanup jobs needed |
| **Atomic operations** | Safe increment for attempt counters |
| **Ephemeral data** | OTPs are temporary by nature; Redis matches this use case |
| **Horizontal scaling** | Redis Cluster supports distributed auth at scale |

MySQL stores **permanent** user records. Redis stores **temporary** OTP codes, pending registrations, and session tokens.

---

## OTP Flow Diagram

### Registration Flow

```
┌──────────┐     POST /register/request-otp      ┌──────────────┐
│  Client  │ ──────────────────────────────────► │ AuthController│
└──────────┘                                       └──────┬───────┘
                                                          │
                                                          ▼
                                                   ┌──────────────┐
                                                   │  AuthService  │
                                                   └──────┬───────┘
                                                          │
                              ┌────────────────────────────┼────────────────────────────┐
                              ▼                            ▼                            ▼
                       ┌────────────┐              ┌──────────────┐              ┌──────────────┐
                       │   MySQL    │              │  OtpService  │              │    Redis     │
                       │ Check email│              │ Generate OTP │              │ Store OTP    │
                       │ not exists │              │              │              │ TTL = 5 min  │
                       └────────────┘              └──────────────┘              └──────────────┘

┌──────────┐     POST /register/verify-otp       ┌──────────────┐
│  Client  │ ──────────────────────────────────► │ AuthController│
└──────────┘     { email, otp }                  └──────┬───────┘
                                                          │
                                                          ▼
                                                   ┌──────────────┐
                                                   │  AuthService  │
                                                   └──────┬───────┘
                                                          │
                              ┌────────────────────────────┼────────────────────────────┐
                              ▼                            ▼                            ▼
                       ┌────────────┐              ┌──────────────┐              ┌──────────────┐
                       │   Redis    │              │   MySQL      │              │    Redis     │
                       │ Verify OTP │              │ Save User    │              │ Session Token│
                       │ Delete key │              │              │              │ TTL = 24 hrs │
                       └────────────┘              └──────────────┘              └──────────────┘
```

### Login Flow

```
Client ──► POST /login/request-otp ──► Generate OTP ──► Redis (TTL 5 min)
Client ──► POST /login/verify-otp  ──► Verify OTP  ──► Issue session token
Client ──► GET  /session/validate ──► Validate token from Redis
```

---

## TTL Explanation

**TTL (Time To Live)** defines how long a Redis key remains valid before automatic deletion.

| Redis Key Pattern | TTL | Purpose |
|-------------------|-----|---------|
| `otp:register:{email}` | 5 minutes | Registration OTP code |
| `otp:login:{email}` | 5 minutes | Login OTP code |
| `otp:attempts:{purpose}:{email}` | 5 minutes | Failed verification attempt counter |
| `pending:register:{email}` | 5 minutes | Pending registration data (JSON) |
| `session:{token}` | 24 hours | Authenticated session token |

**Why TTL matters for OTP:**

- **Security**: Expired OTPs cannot be reused
- **Automatic cleanup**: No cron jobs or background workers needed
- **Resource efficiency**: Memory is freed automatically
- **Configurable**: Adjust via `otp.ttl-minutes` in `application.properties`

```properties
otp.length=6
otp.ttl-minutes=5
otp.max-attempts=3
```

When TTL expires, Redis returns `null` on lookup, and the API responds with `410 Gone` (OTP expired).

---

## Tech Stack

| Technology | Version | Purpose |
|------------|---------|---------|
| Java | 17 | Runtime |
| Spring Boot | 3.2.5 | Application framework |
| Spring Data Redis | 3.2.x | Redis integration via `RedisTemplate` |
| Spring Data JPA | 3.2.x | MySQL persistence |
| MySQL | 8.0 | User storage |
| Redis | 7 | OTP & session storage |
| Lombok | Latest | Boilerplate reduction |
| Maven | 3.9+ | Build tool |
| Docker Compose | 3.x | Container orchestration |

---

## Folder Structure

```
redis-otp-auth-system/
├── pom.xml
├── Dockerfile
├── docker-compose.yml
├── .gitignore
├── README.md
├── postman/
│   └── Redis-OTP-Auth.postman_collection.json
└── src/
    ├── main/
    │   ├── java/com/otpauth/
    │   │   ├── OtpAuthApplication.java
    │   │   ├── config/
    │   │   │   └── RedisConfig.java          # RedisTemplate & OTP properties
    │   │   ├── controller/
    │   │   │   └── AuthController.java       # REST endpoints
    │   │   ├── dto/
    │   │   │   ├── RegisterRequest.java
    │   │   │   ├── LoginRequest.java
    │   │   │   ├── OtpVerifyRequest.java
    │   │   │   ├── OtpResponse.java
    │   │   │   ├── AuthResponse.java
    │   │   │   └── ApiErrorResponse.java
    │   │   ├── entity/
    │   │   │   └── User.java                   # JPA entity
    │   │   ├── exception/
    │   │   │   ├── GlobalExceptionHandler.java
    │   │   │   ├── ResourceNotFoundException.java
    │   │   │   ├── UserAlreadyExistsException.java
    │   │   │   ├── OtpExpiredException.java
    │   │   │   ├── InvalidOtpException.java
    │   │   │   └── OtpAttemptsExceededException.java
    │   │   ├── repository/
    │   │   │   └── UserRepository.java
    │   │   └── service/
    │   │       ├── OtpService.java             # OTP generate/verify via RedisTemplate
    │   │       └── AuthService.java            # Registration & login orchestration
    │   └── resources/
    │       └── application.properties
    └── test/
        └── java/com/otpauth/
            └── OtpAuthApplicationTests.java
```

---

## Prerequisites

- **Docker & Docker Compose** (recommended), or
- Java 17+, Maven 3.9+, MySQL 8.0, Redis 7

---

## Quick Start with Docker

```bash
cd redis-otp-auth-system
docker-compose up --build
```

Services started:

| Service | URL / Port |
|---------|------------|
| Spring Boot App | http://localhost:8084 |
| MySQL | localhost:3312 |
| Redis | localhost:6380 |

Verify health:

```bash
curl http://localhost:8084/api/auth/health
```

Stop services:

```bash
docker-compose down
```

Remove volumes:

```bash
docker-compose down -v
```

---

## Local Development Setup

### 1. Start MySQL and Redis

```bash
docker-compose up mysql redis -d
```

### 2. Run the application

```bash
mvn spring-boot:run
```

Or build and run:

```bash
mvn clean package -DskipTests
java -jar target/redis-otp-auth-system-1.0.0.jar
```

### 3. Environment variables (optional)

| Variable | Default | Description |
|----------|---------|-------------|
| `MYSQL_HOST` | localhost | MySQL host |
| `MYSQL_PORT` | 3306 | MySQL port |
| `MYSQL_DATABASE` | otp_auth_db | Database name |
| `MYSQL_USER` | root | Database user |
| `MYSQL_PASSWORD` | rootpassword | Database password |
| `REDIS_HOST` | localhost | Redis host |
| `REDIS_PORT` | 6379 | Redis port |

---

## Redis Configuration

`RedisConfig.java` configures a `RedisTemplate<String, String>` with string serializers for keys and values:

```java
@Bean
public RedisTemplate<String, String> redisTemplate(RedisConnectionFactory connectionFactory) {
    RedisTemplate<String, String> template = new RedisTemplate<>();
    template.setConnectionFactory(connectionFactory);
    template.setKeySerializer(new StringRedisSerializer());
    template.setValueSerializer(new StringRedisSerializer());
    template.afterPropertiesSet();
    return template;
}
```

`OtpService` uses `RedisTemplate` operations:

```java
// Store OTP with TTL
redisTemplate.opsForValue().set(otpKey, otp, Duration.ofMinutes(5));

// Verify OTP
String storedOtp = redisTemplate.opsForValue().get(otpKey);

// Track failed attempts
redisTemplate.opsForValue().increment(attemptsKey);

// Delete after successful verification
redisTemplate.delete(otpKey);
```

Inspect Redis keys during development:

```bash
docker exec -it otp-auth-redis redis-cli
KEYS otp:*
GET otp:register:john.doe@example.com
TTL otp:register:john.doe@example.com
```

---

## API Endpoints

Base URL: `http://localhost:8084`

### Health Check

```
GET /api/auth/health
```

### Registration

**Step 1 — Request OTP**

```
POST /api/auth/register/request-otp
Content-Type: application/json

{
  "name": "John Doe",
  "email": "john.doe@example.com",
  "phone": "9876543210"
}
```

**Step 2 — Verify OTP**

```
POST /api/auth/register/verify-otp
Content-Type: application/json

{
  "email": "john.doe@example.com",
  "otp": "482913"
}
```

### Login

**Step 1 — Request OTP**

```
POST /api/auth/login/request-otp
Content-Type: application/json

{
  "email": "john.doe@example.com"
}
```

**Step 2 — Verify OTP**

```
POST /api/auth/login/verify-otp
Content-Type: application/json

{
  "email": "john.doe@example.com",
  "otp": "482913"
}
```

### Session Validation

```
GET /api/auth/session/validate
Authorization: Bearer <token>
```

### Error Responses

| HTTP Status | Scenario |
|-------------|----------|
| 400 | Validation error / Invalid OTP |
| 404 | User not found |
| 409 | User already exists |
| 410 | OTP expired |
| 429 | Max OTP attempts exceeded |

---

## Testing Guide

### Using cURL

```bash
# 1. Request registration OTP
curl -X POST http://localhost:8084/api/auth/register/request-otp \
  -H "Content-Type: application/json" \
  -d '{"name":"John Doe","email":"john@example.com","phone":"9876543210"}'

# 2. Check app logs for OTP (DEBUG level), then verify
curl -X POST http://localhost:8084/api/auth/register/verify-otp \
  -H "Content-Type: application/json" \
  -d '{"email":"john@example.com","otp":"YOUR_OTP_HERE"}'

# 3. Request login OTP
curl -X POST http://localhost:8084/api/auth/login/request-otp \
  -H "Content-Type: application/json" \
  -d '{"email":"john@example.com"}'

# 4. Verify login OTP
curl -X POST http://localhost:8084/api/auth/login/verify-otp \
  -H "Content-Type: application/json" \
  -d '{"email":"john@example.com","otp":"YOUR_OTP_HERE"}'

# 5. Validate session
curl http://localhost:8084/api/auth/session/validate \
  -H "Authorization: Bearer YOUR_TOKEN_HERE"
```

### Using Postman

1. Import `postman/Redis-OTP-Auth.postman_collection.json`
2. Run **Register - Request OTP**
3. Copy OTP from application logs
4. Update the OTP in **Register - Verify OTP** and run it
5. The auth token is saved automatically to collection variables

### Run Unit Tests

```bash
mvn test
```

---

## Future Improvements

- [ ] Integrate SMS gateway (Twilio) and email service (SendGrid) for OTP delivery
- [ ] Add JWT-based authentication instead of Redis session tokens
- [ ] Implement rate limiting per IP/email using Redis
- [ ] Add Spring Security with role-based access control
- [ ] Redis Sentinel/Cluster for high availability
- [ ] OTP hashing before storage (store hash, compare hash)
- [ ] Swagger/OpenAPI documentation
- [ ] Audit logging for authentication events
- [ ] Resend OTP endpoint with cooldown period
- [ ] Multi-factor authentication (MFA) support

---

## License

This project is provided for educational and demonstration purposes.
