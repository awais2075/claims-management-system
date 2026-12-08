# Claims Platform

Claims management system: Spring Boot backend and Angular frontend.

## Repository layout

| Path | Contents |
|------|----------|
| `README.md` | How to run (this file) |
| `SOLUTION.md` | Solution write-up |
| `AI_JOURNAL.md` | AI collaboration journal |
| `docs/` | Diagrams, API notes |
| `docker-compose.yml` | Local stack |
| `backend/` | Spring Boot service |
| `frontend/` | Angular app |

## How to run

### Requirements

- Java 21
- Docker (for PostgreSQL in tests and local runs)

### Backend

From `backend/`:

```bash
# Build and run tests (tests start PostgreSQL in Docker automatically)
./mvnw verify

# Run the app with a throwaway PostgreSQL container started for you
./mvnw spring-boot:test-run

# Or run against your own PostgreSQL
DB_URL=jdbc:postgresql://localhost:5432/claims DB_USERNAME=claims DB_PASSWORD=claims ./mvnw spring-boot:run
```

| URL | What it is |
|-----|------------|
| http://localhost:8080/actuator/health | Health check |
| http://localhost:8080/actuator/prometheus | Metrics for Prometheus |
| http://localhost:8080/swagger-ui.html | API docs (Swagger UI) |

Set `LOG_FORMAT=ecs` (or `logstash`) to switch console logs to JSON.

### Frontend

_To be written once the Angular app exists._
