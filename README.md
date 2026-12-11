# Claims Platform

Claims management system: Spring Boot backend and Angular frontend.

## Repository layout

| Path | Contents |
|------|----------|
| `README.md` | How to run (this file) |
| `SOLUTION.md` | Solution write-up |
| `AI_JOURNAL.md` | AI collaboration journal |
| `docs/` | Diagrams, API notes |
| `docker-compose.yml` | Local stack: PostgreSQL and Kafka |
| `backend/` | Spring Boot service |
| `frontend/` | Angular app |

## How to run

### Requirements

- Java 21 (Maven comes with the project: `./mvnw`)
- Docker (PostgreSQL and Kafka, for local runs and for the tests)
- Node.js 22 or later, with npm (frontend)

### Quick start

From the repository root, in three terminals:

```bash
# 1. PostgreSQL and Kafka
docker compose up -d --wait

# 2. Backend on http://localhost:8080 (creates the schema and sample data on first start)
cd backend && ./mvnw spring-boot:run

# 3. Frontend on http://localhost:4200
cd frontend && npm install && npm start
```

Open http://localhost:4200 and sign in with a [sample account](#sample-accounts), password `Claims#2026`:
- `claimant.sg@example.com` to make a claim;
- `reviewer.sg@example.com` or `surveyor.sg@example.com` to work on it;
- `supervisor.sg@example.com` for the claims load page.

**To stop:** press Ctrl+C in the backend and frontend terminals, then run `docker compose stop`. Data is kept for next time; `docker compose down -v` deletes it.

**If ports are taken:** the backend uses 8080 (`SERVER_PORT`), PostgreSQL 5432 (`DB_PORT`) and Kafka 9092 (`KAFKA_PORT`). If you change the backend port, also change the target in `frontend/proxy.conf.json`.

**Tests:**
- Backend: `cd backend && ./mvnw verify`. Tests start their own PostgreSQL and Kafka in Docker.
- Frontend: `cd frontend && npm test`.

### Database and Kafka

PostgreSQL and Kafka run in Docker Compose. From the repository root:

```bash
docker compose up -d --wait     # start both (data is kept in Docker volumes)
docker compose stop             # stop, keeping the data
docker compose down -v          # remove the containers and delete the data
```

PostgreSQL listens on `localhost:5432` with database, user and password `claims`.
Override them with `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD` and `DB_PORT`.

Kafka (one node, KRaft mode) listens on `localhost:9092` for the backend, and on
`kafka:29092` for other containers. Override the host port with `KAFKA_PORT`.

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

From `backend/`, with PostgreSQL, Kafka and Mailpit running (`docker compose up -d --wait`):

```bash
./mvnw spring-boot:run   # run the app on http://localhost:8080
./mvnw verify            # build and run tests (tests start their own PostgreSQL)
```

For a quick throwaway run without Docker Compose, `./mvnw spring-boot:test-run`
starts the app with a temporary PostgreSQL and Kafka, deleted when it stops.
To run without Kafka, set `NOTIFICATIONS_TRANSPORT=direct` (see [Emails through Kafka](#emails-through-kafka)).
To run without an SMTP server, set `EMAIL_SENDER=log`: emails then only go to the log.

| URL | What it is |
|-----|------------|
| http://localhost:8080/actuator/health | Health check |
| http://localhost:8080/actuator/prometheus | Metrics for Prometheus (scrape token or sign-in) |
| http://localhost:8080/swagger-ui.html | API docs (Swagger UI) |
| http://localhost:8025 | Mailpit: every email the backend sent (local SMTP server, nothing is delivered) |

Set `LOG_FORMAT=ecs` (or `logstash`) to switch console logs to JSON.

### Frontend

Angular 22 in `frontend/`. Needs Node.js 22 or later, and the backend running on port 8080.

```bash
cd frontend
npm install
npm start          # http://localhost:4200; /api calls are proxied to the backend
npm test           # unit tests (Vitest)
npm run build      # production build in frontend/dist/
```

Sign in with one of the sample accounts (password `Claims#2026`). The sign-in page lists them under "Sample accounts".

| Who | Starts on | What they can do |
|-----|-----------|------------------|
| Claimant | **My claims** | See their claims and what each needs. **Make a claim**: pick a policy, then say what happened, with motor or property details. Upload documents when asked. Follow the progress. Withdraw a claim. |
| Reviewer, surveyor | **Work queue** | Tabs: my claims, waiting to be picked up, all open, closed. Filter by market, type and stage. Pick up a claim, then on the claim: request documents, move it on, schedule a survey and record findings, approve within the limit (the approve form shows it), reject with a reason, release, add internal notes. The full trail and assignment history are on the side. |
| Supervisor | **Claims load** | For their market, every open claim on one page: counts (open, waiting, older than 7 days, pending approval, with the claimant), claims per stage, and each reviewer's and surveyor's workload. Click any count, stage or person to filter the list. Assign or reassign from the list with a reason, and approve claims above other people's limits. On **Approval limits**, change the reviewer limit in their markets, with a reason. |

All staff can see the limits in their markets, and the history of changes, on **Approval limits**.

Each claim shows only the buttons the person can use at that moment (`GET /api/claims/{id}/actions`). The backend checks every action again, so hiding a button is never the only protection. The menus and route guards follow the roles in the token.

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
signed with `JWT_SECRET` (at least 32 bytes). The default in `application.yml` is
published in this repository, so the app **refuses to start with it** unless
`JWT_ALLOW_DEV_SECRET=true`; `./mvnw spring-boot:run`, `spring-boot:test-run` and
the tests set that for you. A deployed jar must set `JWT_SECRET`.

Changing your password withdraws every token issued before it (each token carries
the account's token version). A token can be refreshed for up to 12 hours after
signing in with the password (`claims.jwt.max-session`); then sign in again.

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

### All endpoints

Every endpoint except sign-in needs `Authorization: Bearer <token>`. Errors are
RFC 9457 problem responses; business rule failures carry a `code`. Full details
and a try-it-out page: http://localhost:8080/swagger-ui.html (sign in with
`POST /api/auth/login`, then paste the token into **Authorize**).

| Area | Endpoint | Who |
|------|----------|-----|
| Sign-in | `POST /api/auth/login`, `GET /api/auth/me`, `POST /api/auth/refresh`, `POST /api/auth/change-password` | Everyone |
| Start-up data | `GET /api/reference` (markets, claim types and loss causes, statuses, document types; sub-statuses and roles for staff), `GET /api/dashboard` | Everyone |
| Policies | `GET /api/policies`, `GET /api/policies/{id}` | Claimants (own); staff (their markets) |
| Claims | `GET /api/claims` (filters: `status`, `subStatus`, `market`, `claimType`, `assignment=MINE\|UNASSIGNED`, `q`, `sort=newest\|oldest`, `page`, `size`), `POST /api/claims`, `GET /api/claims/{id}` | Claimants (own); staff (their markets) |
| History | `GET /api/claims/{id}/timeline` (claimant's view), `GET /api/claims/{id}/events` (full trail), `GET /api/claims/{id}/assignments` | Timeline: both; the rest: staff |
| What can I do? | `GET /api/claims/{id}/actions`: the actions open to you now, to show only working buttons | Both |
| Work on a claim | `POST /api/claims/{id}/pick-up`, `/release`, `/reassignment` (supervisors) | Staff |
| Move a claim | `POST /api/claims/{id}/transitions` (plain moves and rejections), `/document-requests`, `/approval` (within your limit), `/withdrawal` (claimant) | Per the status rules |
| Documents | `GET`/`POST /api/claims/{id}/documents` (multipart: `file`, `documentType`; PDF, JPEG, PNG, HEIC, WebP; 10 MB), `GET .../documents/{documentId}/content` | Both |
| Surveys | `GET`/`POST /api/claims/{id}/surveys`, `POST .../surveys/{surveyId}/completion` | Staff |
| Notes | `GET`/`POST /api/claims/{id}/notes` | Staff |
| Staff list | `GET /api/staff?market=SG&role=REVIEWER` (with workload, for reassigning) | Supervisors, admins |
| Reports | `GET /api/reports/exposure?market=SG` (outstanding liability on open claims, in the market's currency, with each claim's estimate), `GET /api/reports/team-performance?market=SG&days=30` (per person: taken, approved, rejected, handed off, refused over limit, time to decide; built from `claims.events`) | Supervisors |
| Approval limits | `GET /api/approval-limits` (limits in your markets, your own limit, latest changes), `PUT /api/approval-limits/{market}/{role}` (`maxAmount`, `reason`; only for roles ranked below yours, so supervisors set reviewers') | Read: staff. Change: supervisors, in their markets |
| Admin | `GET /api/admin/users`, `GET /api/admin/users/{id}`, `PUT .../status`, `PUT .../roles` | Admins, in the markets they manage |

**How the rules are applied:**
- Status moves follow `claim_status_transitions`. The person needs the move's permission in the claim's market and must be working on the claim, unless they're a supervisor there.
- One person per role on a claim. Picking up a newly received claim starts its review.
- Leaving the survey stage ends the surveyor's part. A final status closes the claim and releases everyone.
- Each action locks the claim row, so two people acting at once are handled in turn; the second gets a clear 409 if the first changed things.
- Roles and permissions are read from the database on every request, so an admin's changes, and locking or deactivating an account, take effect at once.

**Settings:**

| Variable | Default | What |
|----------|---------|------|
| `CORS_ALLOWED_ORIGINS` | `http://localhost:4200` | Browser origins allowed to call the API (comma-separated) |
| `DOCUMENTS_DIR` | `./data/documents` | Where uploaded files are kept (local disk; gitignored) |
| `NOTIFICATIONS_ENABLED` | `true` | The job that sends queued emails every 15 s |
| `EMAIL_SENDER` | `smtp` | `smtp` sends to the SMTP server (Mailpit locally); `log` only writes emails to the log |

### Logging and metrics

**Logs.**
- **Correlation:** every request gets an id (the caller's `X-Request-Id` if it's 8–64 safe characters, otherwise a new one). It's returned in the `X-Request-Id` response header. Each log line of the request carries `[requestId userId]`, and these are fields in JSON logs.
- **Access log** (`com.claims.backend.access`): one line per API call with the method, path, status and time. Server errors are logged at WARN. Query strings aren't logged.
- **Claim event log** (`com.claims.backend.events`): one line per claim trail entry, written once the change is saved, e.g. `Claim SG-MOT-2026-000015 STATUS_CHANGED RECEIVED -> UNDER_REVIEW`.
- **No personal data:** logs carry ids and claim numbers, never names or emails (except the email log with `EMAIL_SENDER=log`).
- **JSON logs:** set `LOG_FORMAT=ecs` (or `logstash`, `gelf`) for one JSON object per line, e.g. in Docker.

**Metrics** at `/actuator/prometheus`: Prometheus sends HTTP Basic, user `prometheus`, password `METRICS_SCRAPE_TOKEN`; a signed-in user can read them too. With no token set, only signed-in users can. `/actuator/metrics` needs a sign-in. Tags are codes only, never ids or names.

| Metric | Type | Tags | What |
|--------|------|------|------|
| `claims_events_total` | counter | `type`, `market`, `claim_type` | Every trail event: submitted, picked up, reassigned, documents, surveys, approvals, refusals over limit, emails |
| `claims_transitions_total` | counter | `market`, `from`, `to` | Status moves |
| `claims_time_to_close_seconds` | timer (histogram) | `market`, `claim_type`, `outcome` | Time from submission to a final status (settled, rejected, withdrawn) |
| `claims_approved_amount` | summary | `market`, `currency` | Approved amounts |
| `claims_documents_size_bytes` | summary | `type` | Uploaded document sizes |
| `claims_open` | gauge | `market`, `stage` | Open claims per stage (zeros included) |
| `claims_waiting` | gauge | `market` | Open claims nobody holds for their stage: the pick-up queue |
| `claims_open_oldest_age_seconds` | gauge | `market` | Age of the oldest open claim |
| `notifications_outbox` | gauge | `status` | Emails pending or failed |
| `notifications_delivery_total` | counter | `event`, `outcome` | Email attempts: sent, retry, failed |
| `auth_signins_total` | counter | `outcome`, `reason` | Password sign-ins, and why they were refused |
| `auth_tokens_refused_total` | counter | | Expired or invalid tokens |
| `http_server_requests_seconds` | timer (histogram) | `uri`, `method`, `status` | Spring's API timings, with buckets for p95 and p99 |

- **Recorded after saving:** counters and timers are recorded only after the change is saved, so refused or failed actions aren't counted.
- **Gauges:** the gauges are recounted from the database every 30 s (`METRICS_BACKLOG_REFRESH`), not on each scrape.

Example, with the backend started with `METRICS_SCRAPE_TOKEN=local-scrape`: `curl -s -u prometheus:local-scrape localhost:8080/actuator/prometheus | grep ^claims_`

### Emails through Kafka

Emails still start in the `notifications` table (the outbox, D9), written in the same transaction as the claim change, so a change that rolls back never sends an email. From there:

1. **Relay:** every 15 s, the relay publishes due emails to the topic `claims.notifications.email` (key: claim id, so a claim's emails stay in order) and marks them `PUBLISHED`. If Kafka is down, they stay `PENDING` and are published once it's back.
2. **Consumer:** the consumer (group `claims-email-sender`) sends each email and marks it `SENT`. A message delivered twice isn't sent twice.
3. **Retries:** a failed send is retried on `…-retry-0` to `…-retry-3` after 1, 2, 4 and 8 minutes, without holding up other emails. After the 5th try the message goes to `claims.notifications.email-dlt` and the email is marked `FAILED`, with the last error in `last_error`.

| Setting | Default | What |
|---------|---------|------|
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` | Kafka brokers |
| `NOTIFICATIONS_TRANSPORT` | `kafka` | `direct` sends from the outbox without Kafka (the previous behaviour) |
| `EMAIL_RETRY_DELAY_MS` | `60000` | First retry delay (doubles each time) |
| `NOTIFICATIONS_ENABLED` | `true` | `false` turns off sending (emails stay queued) |

### Sending emails (SMTP and Mailpit)

The consumer hands each email to an SMTP server. Locally that's **Mailpit**, started by
`docker compose up -d --wait`: it accepts every email on port 1025 and keeps it instead of
delivering it. Open http://localhost:8025 to read what each claimant was sent (received,
documents needed, settled, rejected). If the SMTP server is down, the email is retried as above.

| Setting | Default | What |
|---------|---------|------|
| `EMAIL_SENDER` | `smtp` | `log` writes emails to the log instead (tests, or no SMTP server) |
| `EMAIL_FROM` | `Claims team <claims@example.com>` | Sender address |
| `SMTP_HOST`, `SMTP_PORT` | `localhost`, `1025` | SMTP server (Mailpit) |
| `SMTP_USERNAME`, `SMTP_PASSWORD`, `SMTP_AUTH`, `SMTP_STARTTLS` | empty, empty, `false`, `false` | For a real server: sign-in and TLS |
| `MAILPIT_UI_PORT` | `8025` | Mailpit's web page (docker-compose) |

A mail server outage doesn't mark the backend unhealthy (`/actuator/health`): emails wait and are retried.
The tests send through a real Mailpit container too (`MailpitEmailTest`); the other tests use `EMAIL_SENDER=log`.

**Useful commands:**

```bash
# Topics, and whether the consumer has caught up (LAG 0)
docker exec claims-kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --list
docker exec claims-kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server localhost:9092 --describe --group claims-email-sender
# Emails that were given up on
docker exec claims-kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic claims.notifications.email-dlt --from-beginning --timeout-ms 5000
```

To resend a `FAILED` email after fixing the cause, set it back to `PENDING` in the database:

```sql
UPDATE notifications SET status = 'PENDING', next_attempt_at = now() WHERE id = '…';
```

Delivery is at least once. In the rare case where the mail server accepts an email but the database update fails, that email can be sent again.

