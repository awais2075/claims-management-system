# Solution

A claims platform for motor and property claims across six APAC markets. Claimants
report and track claims; claims staff pick them up, assess them and take them to
settlement or rejection; supervisors see the load across their market.

- **Backend:** Spring Boot 4.2 (Java 21) and PostgreSQL 18, with Kafka for email delivery and a stream of claim events.
- **Frontend:** Angular 22, one app for both kinds of user.
- **How to run:** see the [README quick start](README.md#quick-start).
- **Supporting documents:**
  - [docs/db-design.md](docs/db-design.md): data model and decisions D1–D26;
  - [AI_JOURNAL.md](AI_JOURNAL.md): every request to the AI and what happened to it.

---

## 1. What was built, and what wasn't

I followed the brief's advice: backend first, then a working frontend on top of it.

| Area | Built | Not built (and why) |
|------|-------|---------------------|
| Claimant | Make a claim on one of their policies (motor or property details), see their claims and what each needs, upload documents when asked, follow the progress in plain words, withdraw, get emails | Sign-up and drafts: accounts are pre-seeded and a claim exists only once submitted (D14, D19) |
| Claims staff | Queue of claims waiting to be picked up, "my claims", pick up and release, request documents, schedule and record surveys, approve within an approval limit, reject with a reason, internal notes, full trail | Payment: "settled" means approved (D18) |
| Supervisor | Claims load page: open claims per stage, waiting and ageing claims, each reviewer's and surveyor's workload, reassign from the list, approve above others' limits, team performance (built from the claim event stream), outstanding liability exposure | Case reserves set by staff, and approved claims awaiting payment (see section 9) |
| Admin | API to list users, lock or deactivate them, and change market roles | No admin screens; user creation and password reset |
| Platform | REST API (39 endpoints, OpenAPI/Swagger), JWT sign-in, roles per market, email outbox through Kafka with retries and a dead-letter topic, sent over SMTP (Mailpit locally), claim events on Kafka (`claims.events`) with one consumer, structured logs, Prometheus metrics | Live updates in the browser, deployment (CI/CD, containers for the app) |

**Size:**
- about 7,600 lines of Java and 2,500 of TypeScript and HTML;
- 26 tables;
- 74 backend tests (Testcontainers: real PostgreSQL, Kafka and Mailpit) and 8 frontend unit tests;
- the whole flow was also driven end to end in a real browser.

---

## 2. Assumptions

The brief is deliberately open, so I wrote down how I read it and went ahead.

1. **Policies already exist.** Claims are made against pre-seeded policies, each covering one vehicle or one property (D15). The platform doesn't sell or manage policies.
2. **Accounts are pre-seeded.** There's no sign-up, and staff are set up by an admin (D19).
3. **Markets differ only by currency.** The six markets are SG, MY, HK, TH, ID and PH, each with its own currency. Emails are in English, and times follow the user's browser (D11, D17).
4. **Settled means approved.** Paying the claimant is another system's job (D18).
5. **Two claim types,** motor and property, with a fixed list of causes per type, kept in configuration (D23).
6. **Staff roles** are reviewer, surveyor, supervisor and admin, granted per market. A person can be a reviewer in SG and MY and nothing in TH (D2).
7. **Approval limits are per role and market, in the market's currency** (D28): a reviewer can approve up to 5,000 SGD in Singapore or 60,000,000 IDR in Indonesia, about the same value; supervisors have no limit. The figures are starting placeholders; supervisors now change the reviewer limit in their markets from the Approval limits page, with a reason and a history (D29). The first version used one plain number for every market (D16), which meant S$5,000 in Singapore but Rp5,000 in Indonesia; the assessment feedback pointed this out and it was changed.
8. **Claimants see less than staff.** They see a simple status (Submitted, In progress, Action required, Settled, Rejected, Withdrawn). Staff see the internal step (Under review, Survey scheduled, Pending approval…) (D5).

---

## 3. Architecture

```mermaid
flowchart LR
    subgraph Browser
        A[Angular app<br/>claimant · staff · supervisor]
    end
    subgraph Backend["Spring Boot backend (one service)"]
        API[REST API<br/>controllers]
        SVC[Services<br/>workflow rules]
        RELAY[Outbox relay<br/>every 15 s]
        CONS[Email consumer<br/>retries · dead-letter]
        EVRELAY[Claim event relay<br/>every 5 s]
        PROJ[Team performance<br/>consumer]
    end
    DB[(PostgreSQL<br/>claims · trail · outboxes<br/>team_activity)]
    K[[Kafka<br/>claims.notifications.email<br/>retry-0..3 · dlt]]
    KE[[Kafka<br/>claims.events]]
    OTHER[Finance · fraud · reporting<br/>future consumers]
    MAIL[Email sender<br/>SMTP · Mailpit locally]
    PROM[Prometheus]

    A -- "REST + JWT" --> API --> SVC --> DB
    RELAY -- "read PENDING" --> DB
    RELAY -- publish --> K --> CONS --> MAIL
    CONS -- "mark SENT / FAILED" --> DB
    EVRELAY -- "read unpublished, per claim" --> DB
    EVRELAY -- publish --> KE --> PROJ
    PROJ -- "write team_activity" --> DB
    KE -.-> OTHER
    PROM -. scrape .-> Backend
```

### One service, not several

The backend is a single Spring Boot service, layered as controller, service and repository, with one database.

**Why one:**
- **One consistency boundary.** Claim, assignment, trail and outbox are tightly coupled. One action, such as "approve", changes the claim, ends assignments, writes trail events and queues an email, and all of that has to happen in one transaction.
- **Little to gain from splitting yet.** Separate services would turn that into a distributed transaction or a saga, for no benefit at this size.
- **Time.** A sprint of a few hours.

**Where it would split later:**
- **Notifications** is the natural first service. It already talks only through Kafka, and the message carries everything needed to send the email.
- **Identity** could move to an identity provider (see section 6).
- **Reporting** could move out next: the team performance consumer already builds its read model from `claims.events` alone and never reads the claim tables.

The data is ready for splitting by market: every market-specific row has a `market_code` (D20).

### REST and Kafka

| Uses | Why |
|------|-----|
| **REST** for everything a person does: sign in, make a claim, pick up, approve, upload, and every screen's data | These are requests where the user waits for an answer, including errors such as "above your approval limit" (422) or "someone already picked this up" (409). They need validation and an immediate result. |
| **Kafka** for claim events | Other parts of the business (finance, fraud, reporting) need to react to claims without the claims service calling them, and without slowing the user's action. Each consumer reads at its own pace and can replay from the start. |
| **Kafka** for emails | Sending an email is a side effect that must not slow down or fail the user's action. It must survive the mail server or Kafka being down, and it needs retries with back-off and a dead-letter queue. |

The email flow is a **transactional outbox**:
1. **Queued:** the claim change and its email row are written in one database transaction. So a change that rolls back never sends an email, and an email is never lost.
2. **Published:** a relay publishes due rows to Kafka, keyed by claim so one claim's emails stay in order. With several instances, only a claim's oldest pending email can be picked, so a later one waits until the earlier one is published (or, sending directly, sent or given up on).
3. **Sent:** a consumer sends each email.
4. **Retries:** failed sends are retried on delayed retry topics (1, 2, 4, 8 minutes), then go to a dead-letter topic.

**Running several instances.** Every app instance runs the relay, so they must not pick up the same rows:
- **Claiming rows:** each relay takes one row at a time with `SELECT … FOR UPDATE SKIP LOCKED`. It publishes the row to Kafka and marks it `PUBLISHED` in the same transaction. A row locked by one instance is skipped by the others, so each email is published by one instance only, and adding instances adds throughput. The direct (non-Kafka) sender claims rows the same way.
- **If Kafka fails:** the transaction rolls back, the lock is released and the row stays `PENDING` for the next run.
- **Consumer as a second guard:** the consumer locks the row before sending and skips it if it's already `SENT`. A message delivered twice (Kafka is at-least-once, or the relay's commit failed after Kafka acknowledged) therefore doesn't send twice.
- **What's left:** delivery is at-least-once. If the mail server accepts an email and the app crashes before committing `SENT`, that email is sent again. Closing that gap needs an idempotency key at the email provider (the notification id).

A test runs two relays at once over the same 20 emails and checks that each one is sent exactly once.

This was tested with Kafka stopped: the claim was accepted, its email waited, and it went out when Kafka came back.

### Claim events (event-driven flow)

Every claim action already writes the trail (`claim_events`, append-only) in the same transaction as the change. That trail is published to the topic `claims.events`, so other systems can follow claims without calling the API.

**How it flows:**
1. **Captured:** a database trigger adds a `claim_event_outbox` row for every trail row, in the same transaction. No writer can forget it, and a change that rolls back publishes nothing. The trail itself stays append-only; only the outbox row is updated when published.
2. **Published:** a relay (every 5 s) works one claim at a time. It takes a transaction-scoped advisory lock on the claim, sends the claim's unpublished events in order, keyed by claim id, and marks them published in the same transaction. With several app instances, each claim is published by one instance at a time, so a claim's events always reach the topic in the order they happened.
3. **Consumed:** each consumer group reads at its own pace. The one built here is the **team performance** view (section 9).

**The message (`ClaimEventMessage`, schema version 1):** event id, claim id and number, market, claim type, event type, from and to sub-status, the to-status, from and to assignee, actor, and time. It carries ids and codes only: reasons, notes and amounts stay in the claims database, so the topic holds no personal data beyond ids. Fields are only added; a breaking change means a new version, and consumers skip versions they don't know.

**Guarantees:**
- **At least once.** If Kafka fails mid-claim, the transaction rolls back and the claim is retried from its first unpublished event, so some events are sent again. Consumers dedupe by event id. The team performance consumer inserts with `ON CONFLICT DO NOTHING` on (event, person).
- **Ordered per claim**, not across claims. The consumer here doesn't rely on order anyway: it stores facts and computes figures when read.
- **History included.** Events recorded before the stream existed were added to the outbox by the migration, so a new consumer can build its view from the start.

**What stays REST:** every user action. The user needs an immediate answer (409 if someone else picked the claim up, 422 above an approval limit), so the claim flow itself stays synchronous. Events describe what happened; they don't drive the workflow.

**What's next:** email could become one more consumer of `claims.events` instead of having its own outbox. I kept the email outbox because it works, is tested, and carries the composed email.


---

## 4. Domain model

Full detail: [docs/db-design.md](docs/db-design.md). The core:

```mermaid
erDiagram
    users ||--o{ policies : holds
    policies ||--|| policy_motor_vehicles : "covers (motor)"
    policies ||--|| policy_properties : "covers (property)"
    policies ||--o{ claims : "claimed on"
    claims ||--o| motor_claim_details : has
    claims ||--o| property_claim_details : has
    claims ||--o{ claim_assignments : "worked on by"
    claims ||--o{ claim_events : "trail (append-only)"
    claims ||--o{ claim_documents : has
    claims ||--o{ claim_surveys : has
    claims ||--o{ claim_notes : has
    claims ||--o{ notifications : "emails (outbox)"
    users ||--o{ staff_market_roles : "role per market"
    roles ||--o{ role_permissions : grants
```

**Key choices:**
- **Shared claim table plus one detail table per type (D4).** The workflow is the same for motor and property; only the details differ. Each detail table stays typed and validated.
- **Current state on the claim, history in `claim_events` (D7).** Queues read current state quickly. The trail is append-only, enforced by a database trigger, and records every step, pick-up, reassignment and decision, with who and when.
- **Assignments in their own table (D8),** with start and end. This keeps the history of who held a claim and why it changed hands, and allows a reviewer and a surveyor on the same claim at once. A partial unique index allows one active person per role.
- **Workflow as data (D6).** Statuses, sub-statuses and the 46 allowed moves are lookup tables. Each move says which permission it needs, whether it needs a reason, and which email it sends. Changing the workflow is a data change, not code.
- **Money and keys:**
  - money is `numeric(18,2)` with a currency per claim (D12);
  - keys are UUID v7, safe in URLs and time-ordered (D10);
  - the readable claim number looks like `SG-MOT-2026-000123`.
- **Audit:** the same four audit columns on every table, and a `SYSTEM` user for automatic actions (D21).

---

## 5. The claim workflow

```mermaid
stateDiagram-v2
    [*] --> RECEIVED: claimant submits
    RECEIVED --> UNDER_REVIEW: reviewer picks up
    UNDER_REVIEW --> DOCUMENTS_REQUESTED: request documents
    DOCUMENTS_REQUESTED --> DOCUMENTS_RECEIVED: claimant uploads
    DOCUMENTS_RECEIVED --> SURVEY_REQUIRED
    UNDER_REVIEW --> SURVEY_REQUIRED
    SURVEY_REQUIRED --> SURVEY_SCHEDULED: surveyor picks up, books visit
    SURVEY_SCHEDULED --> SURVEY_COMPLETED: findings + assessed amount
    SURVEY_COMPLETED --> PENDING_APPROVAL
    UNDER_REVIEW --> PENDING_APPROVAL
    PENDING_APPROVAL --> APPROVED: within approver's limit
    APPROVED --> [*]: SETTLED
    UNDER_REVIEW --> REJECTED: with reason
    PENDING_APPROVAL --> REJECTED
    RECEIVED --> WITHDRAWN: claimant
    REJECTED --> [*]
    WITHDRAWN --> [*]
```

(Simplified: there are 46 moves in all, in `claim_status_transitions`.)

**Rules the backend enforces:**
- **Who can move a claim:** a move needs the transition's permission in the claim's market, and the person must be working on the claim. Supervisors are the exception: they may act on any claim in their market.
- **One person per role:** picking up a claim someone already holds in that role gets 409.
- **Approval:** within the approver's highest limit, and never above the policy's cover. A refusal over the limit is itself recorded in the trail.
- **Reasons:** rejecting needs a reason. The claimant sees it, except for suspected fraud.
- **Closing:** a final status closes the claim and releases everyone on it. Leaving the survey stage ends the surveyor's part.
- **Concurrency:** each action locks the claim row (`SELECT … FOR UPDATE`), so two people acting at once are handled in turn. D13 originally planned only an optimistic version check. The row lock gives clearer errors, and contention on one claim is low.

---

## 6. Security

- **Sign-in:** email and password through Spring Security (`AuthenticationManager`, BCrypt). The backend issues its own signed JWT, valid for 1 hour and refreshed by the app before it expires.
- **Checked on every request:** the backend acts as its own OAuth2 resource server and checks the JWT each time.
- **Fresh roles:** roles and permissions per market are read from the database on each request, so an admin's change or an account lock takes effect at once, not at the next sign-in.
- **Not found rather than forbidden:** a claimant sees only their own claims, and staff only claims in their markets. Anything else returns 404, so a claim's existence isn't revealed.
- **Hidden from claimants:** internal steps, staff names, notes, staff-uploaded documents (not even their names) and the reason for a suspected-fraud rejection.
- **Signing key:** the app refuses to start with the development key published in the repository, unless that's explicitly allowed for local runs.
- **Withdrawing tokens:** each token carries the account's token version; a password change bumps it, so older tokens stop working at once. Refresh works for up to 12 hours after signing in with the password.
- **Separation of duties:** an admin can't change their own roles or status, so they can't make themselves a supervisor and approve money.
- **Uploads:** the file's first bytes must match its type (PDF, JPEG, PNG, HEIC, WebP); the browser's word isn't taken for it.
- **Metrics** need a scrape token or a sign-in: they hold business figures such as approved amounts.
- **Errors:** only real conflicts (unique or exclusion violations) are reported as "changed by someone else"; any other database error is a 500 and logged as an error.

**Review after the build:** the endpoints and frontend were reviewed against a checklist after they were built, and the eight findings were fixed with a test each: see `docs/review-2026-12-11.md`.

**Trade-off, and a reversed decision:** I first moved identity to Keycloak (D25). That's the right home in a real deployment, with SSO and MFA, and the roles map straight onto it. But its configuration cost too much time in this sprint, so I reversed it (D26) and kept identity in the app. The token checking is standard, so moving back to an identity provider later changes mainly the sign-in.

---

## 7. Frontend

**One app for two kinds of user:**
- Routes are lazy-loaded, and route guards and the menu follow the roles in the token.
- Each kind of user lands on their own page: claimant → My claims, staff → Work queue, supervisor → Claims load.
- The **claim page is shared:** what it shows depends on who is looking.

**Buttons come from the backend.** `GET /api/claims/{id}/actions` returns what the signed-in person may do right now (pick up as reviewer, approve, reject with these reasons…). The page shows only those buttons, so the workflow rules live in one place, the backend, and the frontend doesn't duplicate them. The backend still checks every action.

**The contract.** The backend owns it (code first), and it's published as OpenAPI at `/v3/api-docs`, with Swagger UI. The frontend's TypeScript types are written by hand to match. **Trade-off:** generating the client from OpenAPI would catch drift automatically; it's the first thing I'd add.

**Asynchronous processing across the tiers:**
- **Backend:** the slow, failure-prone part (email) is asynchronous through the outbox and Kafka. The user's action returns as soon as the database commits.
- **Frontend:** screens reload after each action and on Refresh, but **don't update live**. A claimant waiting for a decision gets an email. Live updates (polling the dashboard, or server-sent events fed from claim events) are on the next-steps list.

**Built with:** standalone components and signals, no UI library, and a proxy to the backend in development.

---

## 8. Operations: logging and metrics

- **Logs:**
  - **Request ids:** every request gets an id (`X-Request-Id`), and every log line carries the request id and user id.
  - **Access log:** one line per API call.
  - **Claim event log:** one line per trail entry, so one claim's whole story can be followed in the log.
  - **JSON:** `LOG_FORMAT=ecs` switches to one JSON object per line.
  - **Privacy:** ids and claim numbers only, never names or emails.
- **Prometheus metrics** (`/actuator/prometheus`):
  - trail events by type, and status moves;
  - time to close, by outcome;
  - approved amounts per currency;
  - sign-ins;
  - email delivery: sent, retry, failed;
  - backlog gauges: open claims per stage, the pick-up queue, the oldest open claim, the email outbox.
- **Recorded only after commit,** so refused actions aren't counted.

---

## 9. The officer's view: workload, performance, exposure

The brief asks what a claims officer needs to manage their workload, and what the system needs to know about outstanding liability.

**Built:**
- **Work queue:** for each reviewer or surveyor, their own claims, the queue waiting to be picked up (oldest first), and each claim's age.
- **Claims load page:** for each supervisor, across their market:
  - counts of open claims, claims waiting to be picked up, claims open more than 7 days, claims pending approval, and claims waiting on the claimant;
  - open claims per stage;
  - claims held per reviewer and surveyor;
  - assign and reassign from the list;
  - **team performance** for the last 30 days, per person: claims taken, approved, rejected, handed off, approvals refused over their limit, and the average time from first taking a claim to deciding it. It's built by a consumer of `claims.events` into its own read model (`team_activity`), and shows how many recent events are still to arrive.

- **Outstanding liability exposure:** what the market's open claims may still cost, in its currency (`GET /api/reports/exposure`).
  - **Each claim's estimate:** `max(0, min(base, sum insured) − excess)`, where base is the latest completed survey's assessed amount, else the claimed amount. Each estimate is labelled *assessed* or *claimed*, because a surveyor's figure is more reliable than the claimant's.
  - **No amount:** a claim with neither amount is counted as *not estimated*, not as zero, so the total never looks better than it is.
  - **On the page:** a tile with the total and the number not estimated; a card breaking it down by stage (where the money is held up), by basis and by claim type; and an estimate column in the open-claims list.
  - **Live, from the claim tables.** Amounts are deliberately not on the event stream, and exposure needs current figures.
  - **One currency per market** (D28), so amounts in different currencies are never added together.

**Not built:**
- **Case reserves.** Real insurers let claims staff set a reserve on each claim, their own estimate of the final cost, and report exposure from that. Here the estimate comes from the assessed or claimed amount. A reserve would be a claim column, an endpoint, a field on the claim screen and a trail event; the estimate would then use it first.
- **Approved claims awaiting payment.** Settled means approved, and payment is another system's job (D18). Approved claims are still owed until paid, but this system can't see when they are, so they're not in the exposure.

I prioritised the workflow and the workload view because nothing else works without them. Exposure and team performance came after, as reports over data the system already keeps.

---

## 10. Testing

- **Backend (69 tests):** Spring Boot tests against real PostgreSQL and Kafka in Testcontainers, with real sign-ins.
  - **The full flow:** one claim from submission to settlement, with six people. It includes a pick-up conflict, a document request and upload, a survey, an approval refused over the limit, a reassignment and the emails.
  - **Rules and access:** approval limits in each market's currency (an Indonesian reviewer can approve Rp8,000,000, which the old plain 5,000 refused), reasons required, fraud hidden from the claimant, market isolation, staff-only notes, admin locks taking effect at once, refresh and password change, CORS.
  - **Kafka email:** delivered once, a duplicate message not sent twice, a bouncing address retried 5 times then sent to the dead-letter topic, rows queued until published, two relays at once sending each email once.
  - **Exposure:** the estimate rule (assessed over claimed, capped at the cover, less the excess, never negative, no amount means not estimated); open claims counted and closed ones dropped; supervisors only.
  - **Claim events:** two relays at once publish each claim's events once and in the trail's order; the consumer turns them into team performance; a redelivered event is counted once; only the market's supervisor can see the report.
  - **Observability:** request ids, logs, metrics.
- **Frontend (8 unit tests):** formatting, and the sign-in service and roles.
- **End to end:** the whole flow driven through the real UI in headless Chrome, as each person in turn, with screenshots reviewed. That review found and fixed six UI issues.

---

## 11. Trade-offs

| Decision | Chosen | Over | Why |
|----------|--------|------|-----|
| Service shape | One service | Microservices | One transaction per action; small scope; time |
| Identity | Own sign-in and JWT | Keycloak (tried, reversed) | Configuration cost in a short sprint; easy to swap back later |
| Workflow | Lookup tables of statuses and moves | Code or a state-machine library | Change the workflow without a release; the database rejects invalid moves |
| Claim types and causes | `application.yml` | Tables | Two types and a short list don't need tables; trade-off: the database can't check them |
| Document requests | Trail event plus email | Own table | Less to build; trade-off: no per-document checklist |
| Concurrency | Row lock per action | Optimistic version only | Clear errors, and contention on one claim is low |
| Emails | Outbox → Kafka → consumer | Send in the request, or Kafka directly from the transaction | No lost or phantom emails; survives Kafka being down |
| Claim events | Trail → outbox (trigger) → `claims.events`, ordered per claim | Change data capture (Debezium), or publish from service code | No extra infrastructure, and no code path can skip it; trade-off: a trigger is less visible than code |
| Delivery guarantee | At least once, skipping emails already sent | Exactly once (Kafka transactions) | Simpler; a rare duplicate email is acceptable |
| Document storage | Local disk with checksum | Object storage | Enough for local runs; the storage class is the one thing to replace |
| Frontend types | Written by hand | Generated from OpenAPI | Time; generation is the first next step |
| UI | Plain CSS | A component library | Fewer dependencies; quick to change |

---

## 12. Working with the AI

The AI wrote the bulk of the code. I directed it, reviewed it, and challenged or overrode it where I disagreed. The [journal](AI_JOURNAL.md) records every request. The main challenges:

| # | What the AI proposed | What I decided, and why |
|---|----------------------|-------------------------|
| 15 | `assigned_to` column on the claim | Accepted a separate assignments table after questioning it, to keep the history of who held a claim |
| 22 | Mixed time and person column names | Same four audit columns everywhere, and a `SYSTEM` user |
| 26 | Loss causes as a table | Claim types and causes from configuration |
| 31–32 | A `document_requests` table | Removed: a request is an email plus a trail event |
| 33–34, 43 | Own roles tables; then Keycloak | Tried Keycloak, then reversed it for configuration problems and time |
| 41 | Explicit types, feature packages, `EntityManager` | `var`, layer packages (controller, service, repository, dto), repositories only |
| 45 | Hand-written password check | Spring Security's standard authentication |

**What I checked rather than trusted:**
- every change was built and tested;
- the flows were run live with curl and in a real browser;
- screenshots were reviewed.

That checking found real bugs that I then fixed:
- a lost update between the Kafka relay and the email consumer;
- a test reaching the wrong Kafka broker;
- an empty actions card on closed claims;
- currency symbols that were ambiguous across markets.

---

## 13. With more time

1. **Case reserves** set by claims staff, used first in the exposure (section 9).
2. **Generated API client** from OpenAPI, plus contract tests in CI.
3. **More consumers of `claims.events`** (finance, fraud), and **live updates** in the browser (server-sent events) for the work queue and claims load.
4. **Identity provider** (Keycloak, Entra ID) for single sign-on and MFA. Plus admin screens for users. Four-eyes approval of approval-limit changes.
5. **Production readiness:**
   - object storage for documents;
   - a production mail server or email service (SPF/DKIM, bounces) behind the existing SMTP sender;
   - container images, CI/CD;
   - the actuator on a separate management port (metrics already need a token);
   - a virus scan on uploads (the file type is already checked against its bytes);
   - sign-in rate limiting and lockout;
   - a multi-broker Kafka;
   - per-market data residency if required.
