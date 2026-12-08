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

#### Sample accounts

All use the password `Claims#2026` (local development only). They're seeded by
Flyway: people and policies in `db/seed/V3__sample_accounts.sql`, password hashes
and staff roles in `db/seed/V5__sample_passwords_and_roles.sql`.

| Sign in as | Who | Roles |
|------------|-----|-------|
| `claimant.<market>@example.com` | One claimant per market (`sg`, `my`, `hk`, `th`, `id`, `ph`), each with a motor and a property policy | `CLAIMANT` |
| `reviewer.<market>@example.com` | Reviewer in that market | e.g. `SG_REVIEWER` |
| `surveyor.<market>@example.com` | Surveyor in that market | e.g. `SG_SURVEYOR` |
| `supervisor.<market>@example.com` | Supervisor in that market | e.g. `SG_SUPERVISOR` |
| `reviewer.sgmy@example.com` | Reviewer working in two markets | `SG_REVIEWER`, `MY_REVIEWER` |
| `admin@example.com` | Regional admin | `ADMIN` in all six markets |

`claimant.sg@example.com` also holds a lapsed motor policy (`POL-SG-M-0003`), for
testing that claims on inactive policies are refused.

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

### Sign-in

The backend signs people in through Spring Security (email and BCrypt password,
checked by its `AuthenticationManager`) and issues its own JWT access token (D26). Every other
API call needs it as `Authorization: Bearer <token>`; the backend checks its
signature, issuer and expiry.

```bash
# Sign in: returns accessToken, expiresIn (seconds) and the user with their roles
TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"claimant.sg@example.com","password":"Claims#2026"}' \
  | python3 -c 'import json,sys;print(json.load(sys.stdin)["accessToken"])')

# Is the token valid? 200 with who it belongs to, or 401 (the WWW-Authenticate header says why)
curl -i http://localhost:8080/api/auth/me -H "Authorization: Bearer $TOKEN"
```

| Response | When |
|----------|------|
| 200 | Signed in |
| 400 | Email or password missing |
| 401 | Wrong email or password, or the account isn't active (one message for all, so emails can't be probed) |

The token's `roles` claim is `CLAIMANT` for claimants, or `{MARKET}_{ROLE}` per
grant for staff, e.g. `SG_REVIEWER`. Tokens last 1 hour (`JWT_TTL`). They're
signed with `JWT_SECRET` (at least 32 bytes); the default in `application.yml`
is for local development only, so set your own anywhere else.

### Claims API

`POST /api/claims` submits a claim. It needs a claimant's access token (role
`CLAIMANT`, see Sign-in) and accepts only that claimant's own policies.

```json
{
  "policyId": "30000000-0000-0000-0000-000000000001",
  "lossCause": "COLLISION",
  "incidentAt": "2026-12-07T09:30:00+08:00",
  "incidentLocation": "PIE towards Changi, exit 9",
  "description": "Rear-ended in slow traffic.",
  "claimedAmount": 2450.50,
  "motor": { "driverName": "Wei Ling Tan", "driverIsPolicyholder": true, "thirdPartyInvolved": false }
}
```

Send `motor` for a motor policy, or `property` (`damagedItems`, `habitable`,
`emergencyRepairsDone`) for a property policy. Loss causes per claim type are in
`claims.types` in `application.yml`.

| Response | When |
|----------|------|
| 201 | Created, with claim number such as `SG-MOT-2026-000001` |
| 400 | Missing or invalid fields, listed under `errors` |
| 401 | No valid token |
| 403 | Signed in, but not a claimant |
| 404 | Policy doesn't exist or isn't the caller's |
| 422 | Business rule broken; `code` is `POLICY_NOT_ACTIVE`, `INCIDENT_OUTSIDE_COVER`, `INVALID_LOSS_CAUSE` or `DETAILS_DONT_MATCH_POLICY` |

Each new claim starts as `SUBMITTED / RECEIVED`, with a `SUBMITTED` trail entry and a
queued `CLAIM_SUBMITTED` email.

