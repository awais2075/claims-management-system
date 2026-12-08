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

### Keycloak (sign-in and roles)

Keycloak runs in Docker Compose next to PostgreSQL:

```bash
docker compose up -d --wait     # starts PostgreSQL and Keycloak
```

| What | Where |
|------|-------|
| Admin console | http://localhost:8180 (user `admin`, password `admin`; override with `KEYCLOAK_ADMIN` / `KEYCLOAK_ADMIN_PASSWORD`) |
| Realm | `claims`, imported from `keycloak/realm/claims-realm.json` |
| Roles | `CLAIMANT`, plus `{MARKET}_{ROLE}` for each market, e.g. `SG_REVIEWER`, `MY_SUPERVISOR` (25 in all) |
| Clients | `claims-frontend` (Angular sign-in, http://localhost:4200) and `claims-backend` (read-only access to users and roles; dev secret `claims-backend-dev-secret`) |

Keycloak stores its data in a `keycloak` database on the same PostgreSQL server.
On a fresh volume it's created automatically by `docker/postgres/init`. On an older
volume, create it once with `docker exec claims-postgres createdb -U claims keycloak`.

The realm file is imported only when the realm doesn't exist yet. To re-import after
editing it, delete the `claims` realm in the admin console and restart Keycloak with
`docker compose up -d --force-recreate keycloak`.

The settings are for local development only: plain HTTP, default admin password
and a fixed client secret.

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
