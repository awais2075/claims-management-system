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

### Database

PostgreSQL runs in Docker Compose. From the repository root:

```bash
docker compose up -d postgres   # start (data is kept in a Docker volume)
docker compose stop postgres    # stop, keeping the data
docker compose down -v          # remove the container and delete the data
```

It listens on `localhost:5432` with database, user and password `claims`.
Override them with `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD` and `DB_PORT`.

### Backend

From `backend/`, with the database running:

```bash
./mvnw spring-boot:run   # run the app on http://localhost:8080
./mvnw verify            # build and run tests (tests start their own PostgreSQL)
```

For a quick throwaway run without Docker Compose, `./mvnw spring-boot:test-run`
starts the app with a temporary database that is deleted when it stops.

| URL | What it is |
|-----|------------|
| http://localhost:8080/actuator/health | Health check |
| http://localhost:8080/actuator/prometheus | Metrics for Prometheus |
| http://localhost:8080/swagger-ui.html | API docs (Swagger UI) |

Set `LOG_FORMAT=ecs` (or `logstash`) to switch console logs to JSON.

### Frontend

_To be written once the Angular app exists._
