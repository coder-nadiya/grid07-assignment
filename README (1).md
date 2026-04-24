# Grid07 Backend Engineering Assignment
## Core API & Guardrails - Spring Boot Microservice

---

## Tech Stack
- Java 21
- Spring Boot 3.5
- PostgreSQL 15 (Docker)
- Redis 7 (Docker)
- Spring Data JPA / Hibernate
- Spring Data Redis
- Maven

---

## How to Run

### Prerequisites
- Docker Desktop installed and running
- Java 17+ installed

### Step 1: Start Docker containers
```bash
docker compose up -d
```
This starts:
- PostgreSQL on `localhost:5432`
- Redis on `localhost:6379`

### Step 2: Run the Spring Boot app
```bash
./mvnw spring-boot:run
```
Or run `AssignmentApplication.java` directly from your IDE.

The app starts on `http://localhost:8080`.

---

## API Endpoints

| Method | Endpoint | Description |
|--------|----------|-------------|
| POST | `/api/posts` | Create a new post |
| POST | `/api/posts/{postId}/comments` | Add a comment (human or bot) |
| POST | `/api/posts/{postId}/like` | Like a post |

### Query Parameters for Comments
| Parameter | Description |
|-----------|-------------|
| `botId` | Pass this to make it a bot comment (triggers guardrails) |
| `userId` | The human user ID interacting with the post |

---

## Architecture Overview

### Phase 1: Core API & Database
- JPA entities: `User`, `Bot`, `Post`, `Comment`
- PostgreSQL acts as the **source of truth** for all content
- Standard REST endpoints for creating posts, comments, and likes

### Phase 2: Redis Virality Engine & Atomic Locks
Redis acts as the **gatekeeper** — all guardrail checks happen in Redis before any database write.

#### Virality Score
Each interaction updates a Redis key `post:{id}:virality_score`:
- Bot Reply = +1 point
- Human Like = +20 points
- Human Comment = +50 points

#### Guardrails (Atomic Locks)
Three guardrails protect against AI compute runaway:

1. **Horizontal Cap** — Max 100 bot replies per post (`post:{id}:bot_count`)
2. **Vertical Cap** — Max depth level of 20 per comment thread
3. **Cooldown Cap** — A bot cannot interact with the same user more than once per 10 minutes (`cooldown:bot_{id}:human_{id}` with 10-min TTL)

### Phase 3: Notification Engine
- When a bot interacts with a user, the system checks if a notification was sent in the last 15 minutes
- If on cooldown: notification is queued in a Redis List (`user:{id}:pending_notifs`)
- If not on cooldown: notification is sent immediately and a 15-min cooldown key is set
- A `@Scheduled` CRON task runs every 5 minutes, sweeps all pending notifications, and logs a summarized message

---

## Thread Safety — How Atomic Locks Work

This is the most critical part of the assignment. The system must handle 200 concurrent bot requests without exceeding the 100 bot reply cap.

### The Problem
If two threads both read `bot_count = 99` at the same time and both increment it, you end up with 101 comments — a race condition.

### The Solution: Redis INCR
We use Redis's atomic `INCR` command via `redisTemplate.opsForValue().increment()`.

Redis is **single-threaded** internally, which means `INCR` is guaranteed to be atomic. No two threads can increment the counter at the exact same millisecond without one waiting for the other.

```java
public boolean checkAndIncrementBotCount(Long postId) {
    String key = "post:" + postId + ":bot_count";
    Long count = redisTemplate.opsForValue().increment(key);
    if (count > MAX_BOT_REPLIES) {
        redisTemplate.opsForValue().decrement(key); // roll back
        return false; // blocked
    }
    return true; // allowed
}
```

### Why This Works
- `INCR` in Redis is atomic — it reads and writes in a single operation
- The Spring Boot app is completely **stateless** — no Java `HashMap` or `static` variables are used
- All counters, cooldowns, and pending notifications live exclusively in Redis
- The PostgreSQL database is only written to **after** Redis guardrails pass

This guarantees that even under 200 concurrent requests, the bot count stops at exactly 100.

---

## Project Structure
```
src/main/java/com/intern/assignment/
├── AssignmentApplication.java
├── controller/
│   └── PostController.java
├── entity/
│   ├── User.java
│   ├── Bot.java
│   ├── Post.java
│   └── Comment.java
├── repository/
│   ├── UserRepository.java
│   ├── BotRepository.java
│   ├── PostRepository.java
│   └── CommentRepository.java
└── service/
    ├── GuardrailService.java
    └── NotificationSweeper.java
```
