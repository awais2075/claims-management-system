# Database design: Claims Management Portal

Status: **all open questions decided** (last updated 2026-12-08). Nothing here is built yet;
it becomes Flyway migrations next. The decisions log is in section 2.

## 1. Scope

- **Claimants** submit claims against their own policies and get email
  notifications when a claim is submitted, needs more documents, is settled or
  is rejected.
- **Claims staff** process claims. Roles: reviewer, surveyor, supervisor, admin
  (extensible).
- **Two claim types:** motor and property.
- **Policies** are pre-seeded. A user can hold several policies; each policy
  covers exactly one vehicle or one property.
- **Six APAC markets:** Singapore, Malaysia, Hong Kong, Thailand, Indonesia and
  the Philippines. Each market differs only by its currency; emails are in English.
- **Full trail** of every claim: each step, who picked it up, every reassignment
  and who made it.

**Out of scope for now:** draft claims (a claim exists only once it's submitted),
policies covering more than one vehicle or property, payment of settled claims,
and sign-up (all accounts are pre-seeded).

**Deployment:** one database for all six markets.

## 2. Design decisions

| # | Decision | Why |
|---|----------|-----|
| D1 | One `users` table with `user_type` = `CLAIMANT` or `STAFF` | One login, one email per person, as requested. Staff-only fields are nullable and enforced with a check constraint. |
| D2 | Staff roles are granted **per market** (`staff_market_roles`) | A person can be a reviewer in SG and MY but nothing in TH. Access checks are always "role + market". |
| D3 | Roles map to **permissions** (`role_permissions`) | Rules like "who can reassign" depend on permissions, not hard-coded role names, so adding a role needs no code change. |
| D4 | Claims use a shared `claims` table plus one detail table per type (`motor_claim_details`, `property_claim_details`) | The workflow (status, assignment, documents, trail) is shared, while type-specific fields stay typed and validated. Better than one wide table full of nulls, or untyped JSON. |
| D5 | **Status** is what the claimant sees; **sub-status** is the internal step | Claimants see "Action required"; staff see "Documents requested". Each sub-status belongs to exactly one status. |
| D6 | Statuses, sub-statuses and allowed transitions live in **lookup tables** with text codes | The workflow can change without a schema migration, and the database rejects invalid moves. Core codes are mirrored as Java enums. |
| D7 | The claim keeps its **current** state in columns; **history** lives in an append-only `claim_events` table | Queues query current state fast; the trail is never edited. |
| D8 | Assignments get their own table (`claim_assignments`) with start and end times. **Decided 2026-12-08.** | Keeps the history of every staff member who worked on a claim: who had it, from when to when, who handed it over and why. Also allows a reviewer and a surveyor at once. Rejected: an `assigned_to` column on `claims` (overwritten on each reassignment, so history is lost), and having both the column and the table (the same fact in two places). |
| D9 | Notifications are written to a table in the same transaction as the status change (outbox), then sent by a worker | No email is lost if the mail server is down, and no email goes out for a change that rolled back. |
| D10 | UUID v7 primary keys (`uuidv7()`, built into PostgreSQL 18) plus a human-readable claim number | IDs are safe to expose in URLs and sort by creation time. Claimants quote the claim number, e.g. `SG-MOT-2026-000123`. |
| D11 | All timestamps are `timestamptz` (stored in UTC) and shown in each user's own time zone, taken from their browser | Six markets span several time zones, so nothing is stored per market. |
| D12 | Money is `numeric(18,2)` with a `currency_code` on the claim | No floating-point errors. Each market has its own currency. |
| D13 | `claims.version` for optimistic locking | Two staff picking up the same claim at the same moment: one succeeds, the other gets a conflict. |
| D14 | **No draft claims.** A claim is created already submitted, in sub-status `RECEIVED`. **Decided 2026-12-08.** | Out of scope for now. Every claim in the database is a real submission, so there's no draft clean-up and no half-filled rows. |
| D15 | **Pre-seeded `policies` table.** A user can hold many policies; each policy covers exactly one insured item, held in `policy_motor_vehicles` or `policy_properties`. **Decided 2026-12-08.** | The vehicle or property belongs to the policy, so it's stored once there, not retyped on every claim. A claim must point to a policy the claimant holds, in the same market and of the same type, and the database enforces this. |
| D16 | **Approval limits per staff role** (`approval_limits`): one plain number per role, the same in every market and not tied to a currency. **Decided 2026-12-08.** | A claim can only be approved by someone whose role limit covers the approved amount. Larger claims wait in `PENDING_APPROVAL` for someone with a higher limit. |
| D17 | **Six markets, each defined only by its currency:** SG (SGD), MY (MYR), HK (HKD), TH (THB), ID (IDR), PH (PHP). No per-market language or time zone. **Decided 2026-12-08.** | Keeps reference data minimal. English-only emails need one template per event; times follow each user's own time zone. |
| D18 | **Settled means approved.** `SETTLED` has one sub-status, `APPROVED`; payment is out of scope. **Decided 2026-12-08.** | The "settled" email goes out on approval, and the claim closes then. |
| D19 | **All accounts are pre-seeded**, claimants and staff, with policies. No sign-up. Seed data loads in every environment. **Decided 2026-12-08.** | The seed is the only way users and policies get into the system, so it can't be limited to local and test. |
| D20 | **One database** for all six markets. **Decided 2026-12-08.** | Simplest to run. Every market-specific table already has a `market_code`, so the data could be split by market later without changing the schema. |

## 3. Entity overview

```mermaid
erDiagram
    markets ||--o{ users : "home market"
    users ||--o{ staff_market_roles : "staff has"
    roles ||--o{ staff_market_roles : ""
    markets ||--o{ staff_market_roles : ""
    roles ||--o{ role_permissions : ""
    permissions ||--o{ role_permissions : ""
    roles ||--o| approval_limits : ""

    users ||--o{ policies : "holds"
    markets ||--o{ policies : "issued in"
    policies ||--o| policy_motor_vehicles : "if MOTOR"
    policies ||--o| policy_properties : "if PROPERTY"

    policies ||--o{ claims : "claimed under"
    users ||--o{ claims : "claimant submits"
    claims ||--o| motor_claim_details : "if MOTOR"
    claims ||--o| property_claim_details : "if PROPERTY"
    claim_statuses ||--o{ claim_sub_statuses : "has"
    claim_sub_statuses ||--o{ claims : "current"
    claim_sub_statuses ||--o{ claim_status_transitions : "from / to"

    claims ||--o{ claim_assignments : ""
    users ||--o{ claim_assignments : "assignee"
    claims ||--o{ claim_events : "trail"
    claims ||--o{ claim_documents : ""
    claims ||--o{ document_requests : ""
    document_requests |o--o| claim_documents : "fulfilled by"
    claims ||--o{ claim_surveys : ""
    claims ||--o{ claim_notes : ""
    claims ||--o{ notifications : ""
    notification_templates ||--o{ notifications : ""
```

## 4. Tables

Column types are PostgreSQL. Unless stated otherwise, every table has
`created_at timestamptz not null default now()`, and mutable tables also have
`updated_at`.

### 4.1 Reference data

**`markets`**: the six markets, each defined only by its currency (D17).

| Column | Type | Notes |
|--------|------|-------|
| `code` | `char(2)` PK | ISO country code; also the claim number prefix |
| `name` | `text` | |
| `currency_code` | `char(3)` | ISO 4217 |
| `active` | `boolean` | |

Seed:

| `code` | `name` | `currency_code` |
|--------|--------|-----------------|
| `SG` | Singapore | `SGD` |
| `MY` | Malaysia | `MYR` |
| `HK` | Hong Kong | `HKD` |
| `TH` | Thailand | `THB` |
| `ID` | Indonesia | `IDR` |
| `PH` | Philippines | `PHP` |

Amounts in IDR run into the hundreds of millions; `numeric(18,2)` holds them comfortably.

**`claim_types`**: `MOTOR`, `PROPERTY` (code PK, name, short code `MOT`/`PRP` for claim numbers).
Also the product line of a policy.

**`loss_causes`**: what happened, valid per claim type.

| Column | Type | Notes |
|--------|------|-------|
| `code` | `text` PK | e.g. `COLLISION`, `THEFT`, `FLOOD`, `FIRE`, `WINDSCREEN`, `WATER_DAMAGE`, `STORM` |
| `claim_type` | `text` FK → `claim_types` | |
| `name` | `text` | |

### 4.2 Users, roles, permissions, approval limits

**`users`**: claimants and staff (D1).

| Column | Type | Notes |
|--------|------|-------|
| `id` | `uuid` PK | `default uuidv7()` |
| `user_type` | `text` | `CLAIMANT` or `STAFF` (check) |
| `email` | `text` | Unique, case-insensitive (unique index on `lower(email)`) |
| `password_hash` | `text` null | Null if staff sign in through SSO (Security comes later) |
| `full_name` | `text` | |
| `phone` | `text` null | E.164 format |
| `home_market` | `char(2)` FK → `markets` | Claimant: where they hold policies. Staff: where they're based |
| `employee_code` | `text` null | Staff only; unique |
| `status` | `text` | `ACTIVE`, `INACTIVE`, `LOCKED` |
| `last_login_at` | `timestamptz` null | |

Check: `user_type = 'STAFF'` if and only if `employee_code is not null`.

**`roles`**: `REVIEWER`, `SURVEYOR`, `SUPERVISOR`, `ADMIN` (code PK, name, description).
Claimants have no role row; `user_type = 'CLAIMANT'` is enough.

**`staff_market_roles`**: which staff member holds which role in which market (D2).

| Column | Type | Notes |
|--------|------|-------|
| `user_id` | `uuid` FK → `users` | Must be a `STAFF` user (checked in the service layer or a trigger) |
| `market_code` | `char(2)` FK → `markets` | |
| `role_code` | `text` FK → `roles` | |
| `granted_by` | `uuid` FK → `users` | |
| `granted_at` | `timestamptz` | |
| | | PK (`user_id`, `market_code`, `role_code`) |

**`permissions`** and **`role_permissions`** (D3). Starting set:

| Permission | Reviewer | Surveyor | Supervisor | Admin |
|------------|:--:|:--:|:--:|:--:|
| `CLAIM_VIEW` (in own markets) | ✓ | ✓ | ✓ | ✓ |
| `CLAIM_PICK_UP` (self-assign from queue) | ✓ | ✓ | ✓ | |
| `CLAIM_RELEASE` (give own claim back to queue) | ✓ | ✓ | ✓ | |
| `CLAIM_REASSIGN` (move a claim to another person) | | | ✓ | |
| `CLAIM_REQUEST_DOCUMENTS` | ✓ | ✓ | ✓ | |
| `SURVEY_RECORD` | | ✓ | | |
| `CLAIM_APPROVE` (within the approval limit) / `CLAIM_REJECT` | ✓ | | ✓ | |
| `USER_MANAGE` | | | | ✓ |

**`approval_limits`**: the most each staff role can approve (D16). One plain
number per role, the same in every market and not tied to a currency.

| Column | Type | Notes |
|--------|------|-------|
| `role_code` | `text` PK, FK → `roles` | Staff roles with `CLAIM_APPROVE` only |
| `max_amount` | `numeric(18,2)` null | A plain number. Null means no upper limit |

Example seed (placeholder numbers):

| Role | Max amount |
|------|-----------:|
| REVIEWER | 5,000 |
| SUPERVISOR | no limit |

The same number applies whatever the claim's currency: a reviewer can approve
up to 5,000 SGD or up to 5,000 IDR.

**How approval works:**
- A reviewer who finishes reviewing moves the claim to `PENDING_APPROVAL`.
- To approve, the person needs `CLAIM_APPROVE` in the claim's market (through
  their role there), and the claim's `approved_amount` must be at or below that
  role's limit. If they hold several roles in that market, the highest limit counts.
- If the amount is above their limit, approval is refused and the claim stays in
  `PENDING_APPROVAL` for someone with a higher limit. A supervisor can reassign
  it to that person.
- The limit applied is copied into the `CLAIM_APPROVED` event's `details`. The
  trail then shows which limit allowed the approval, even if limits change later.

### 4.3 Policies (pre-seeded)

Policies are loaded as seed data, not created in the portal. A user can hold
many policies; each policy covers exactly one vehicle or one property (D15).

**`policies`**

| Column | Type | Notes |
|--------|------|-------|
| `id` | `uuid` PK | |
| `policy_number` | `text` | Unique. What the claimant sees on their policy document |
| `policyholder_id` | `uuid` FK → `users` | Must be a `CLAIMANT` user |
| `market_code` | `char(2)` FK → `markets` | |
| `claim_type` | `text` FK → `claim_types` | Product line: `MOTOR` or `PROPERTY` |
| `status` | `text` | `ACTIVE`, `LAPSED`, `CANCELLED` |
| `start_date` / `end_date` | `date` | Period of cover |
| `sum_insured` | `numeric(18,2)` | Most the policy pays out |
| `deductible` | `numeric(18,2)` | Excess the claimant pays themselves |
| `currency_code` | `char(3)` | Same as the market's currency |
| | | Unique (`id`, `policyholder_id`, `market_code`, `claim_type`), used by the claims foreign key below |

Index: (`policyholder_id`) for "my policies".

**`policy_motor_vehicles`**: the one vehicle a `MOTOR` policy covers.

| Column | Type | Notes |
|--------|------|-------|
| `policy_id` | `uuid` PK, FK → `policies` | One row per policy, so one vehicle per policy |
| `claim_type` | `text` | Always `MOTOR` (check); with `policy_id`, a FK to `policies (id, claim_type)` so a property policy can't get a vehicle |
| `registration_no` | `text` | |
| `make`, `model` | `text` | |
| `year` | `smallint` | |
| `chassis_no` | `text` null | |

**`policy_properties`**: the one property a `PROPERTY` policy covers. Same
`policy_id` and `claim_type` pattern (always `PROPERTY`).

| Column | Type |
|--------|------|
| `property_type` | `text` (`RESIDENTIAL`, `COMMERCIAL`) |
| `address_line1`, `address_line2` | `text` |
| `city`, `state_province`, `postal_code` | `text` |
| `ownership` | `text` (`OWNER`, `TENANT`, `LANDLORD`) |

**Seeding (D19):** all accounts are pre-seeded; there is no sign-up. Flyway
migrations insert:
- claimant users with their policies, vehicles and properties in each market;
- staff users with their roles per market;
- roles, permissions and approval limits.

Seed data lives in its own folder (`db/seed`) so it's easy to find and change,
and it loads in every environment, because it's the only way accounts and
policies get into the system.

### 4.4 Claims

**`claims`**: one row per claim, holding its current state.

| Column | Type | Notes |
|--------|------|-------|
| `id` | `uuid` PK | |
| `claim_number` | `text` | Unique. `{market}-{type}-{year}-{6-digit seq}`, e.g. `SG-MOT-2026-000123`. Issued on submission |
| `policy_id` | `uuid` | The policy claimed under |
| `claimant_id` | `uuid` FK → `users` | |
| `market_code` | `char(2)` FK → `markets` | Copied from the policy |
| `claim_type` | `text` FK → `claim_types` | Copied from the policy |
| `loss_cause` | `text` FK → `loss_causes` | Must match `claim_type` |
| `incident_at` | `timestamptz` | When it happened |
| `incident_location` | `text` | Where it happened (for property claims, usually the insured address) |
| `description` | `text` | Claimant's account |
| `claimed_amount` | `numeric(18,2)` null | |
| `approved_amount` | `numeric(18,2)` null | Set on approval |
| `approved_by` | `uuid` FK → `users` null | Who approved |
| `approved_at` | `timestamptz` null | |
| `currency_code` | `char(3)` | Copied from the policy |
| `status_code` | `text` FK → `claim_statuses` | Current status, kept in step with `sub_status_code` |
| `sub_status_code` | `text` FK → `claim_sub_statuses` | Current sub-status; `RECEIVED` on creation |
| `submitted_at` | `timestamptz` | Always set; claims are created on submission (D14) |
| `closed_at` | `timestamptz` null | Set when settled (approved), rejected or withdrawn |
| `version` | `int` | Optimistic locking (D13) |
| `created_by` / `updated_by` | `uuid` FK → `users` | |

Foreign key (`policy_id`, `claimant_id`, `market_code`, `claim_type`) →
`policies (id, policyholder_id, market_code, claim_type)`. The database then
guarantees a claimant can only claim on their own policy, and that the claim's
market and type match the policy.

**Checked at submission** (in the service, because they depend on dates): the
policy is `ACTIVE`, and `incident_at` falls between `start_date` and `end_date`.
If not, the submission is refused with a clear message and no claim is created.
`POLICY_INACTIVE` remains for problems found later, during review.

A policy can have many claims over its life.

Indexes: (`market_code`, `status_code`, `sub_status_code`) for work queues;
(`claimant_id`, `submitted_at desc`) for "my claims"; (`policy_id`, `incident_at`)
for spotting duplicate claims.

**`claim_number_sequences`**: (`market_code`, `claim_type`, `year`) PK, `last_value int`.
Incremented with `UPDATE … RETURNING` inside the submit transaction, so numbers have
no gaps and no duplicates per market, type and year.

**`motor_claim_details`**: what happened in this motor incident (one row per
`MOTOR` claim; PK and FK = `claim_id`, same `claim_type` check as the policy tables).
The vehicle itself comes from the policy.

| Column | Type |
|--------|------|
| `driver_name` | `text` |
| `driver_license_no` | `text` null |
| `driver_is_policyholder` | `boolean` |
| `third_party_involved` | `boolean` |
| `third_party_details` | `text` null |
| `police_report_no` | `text` null |
| `preferred_workshop` | `text` null |

**`property_claim_details`**: what happened in this property incident (one row
per `PROPERTY` claim). The property itself comes from the policy.

| Column | Type |
|--------|------|
| `damaged_items` | `text` |
| `is_habitable` | `boolean` null |
| `emergency_repairs_done` | `boolean` |

### 4.5 Status and sub-status (D5, D6)

**`claim_statuses`**: what the claimant sees.
**`claim_sub_statuses`**: the internal step; `status_code` FK, plus `is_terminal`.

| Status (claimant sees) | Sub-statuses (staff see) | Email to claimant |
|------------------------|--------------------------|:--:|
| `SUBMITTED` | `RECEIVED` (waiting in queue; every claim starts here) | ✓ submitted |
| `IN_PROGRESS` | `UNDER_REVIEW`, `DOCUMENTS_RECEIVED`, `SURVEY_REQUIRED`, `SURVEY_SCHEDULED`, `SURVEY_COMPLETED`, `PENDING_APPROVAL` | |
| `ACTION_REQUIRED` | `DOCUMENTS_REQUESTED` | ✓ more documents needed |
| `SETTLED` | `APPROVED` (settled means approved; payment is out of scope, D18) | ✓ settled |
| `REJECTED` | `NOT_COVERED`, `POLICY_INACTIVE`, `INSUFFICIENT_EVIDENCE`, `DUPLICATE`, `FRAUD_SUSPECTED` | ✓ rejected |
| `WITHDRAWN` | `WITHDRAWN_BY_CLAIMANT` | |

`FRAUD_SUSPECTED` is shown to the claimant only as "Rejected"; its reason
text comes from the template, not the sub-status name.

**`claim_status_transitions`**: the only moves the system allows. Creating a
claim isn't a transition: it always starts in `RECEIVED`, and the
`CLAIM_SUBMITTED` email is sent then.

| Column | Type | Notes |
|--------|------|-------|
| `from_sub_status` | `text` FK | |
| `to_sub_status` | `text` FK | |
| `required_permission` | `text` FK → `permissions` | Null when the claimant does it (withdraw, upload) |
| `notification_event` | `text` null | e.g. `DOCUMENTS_REQUIRED`; creates a notification when set |
| `requires_reason` | `boolean` | Rejection, reassignment and similar moves must say why |
| | | PK (`from_sub_status`, `to_sub_status`) |

Example rows:

| From | To | Permission | Email |
|------|----|-----------|-------|
| `RECEIVED` | `UNDER_REVIEW` | `CLAIM_PICK_UP` | |
| `UNDER_REVIEW` | `DOCUMENTS_REQUESTED` | `CLAIM_REQUEST_DOCUMENTS` | `DOCUMENTS_REQUIRED` |
| `DOCUMENTS_REQUESTED` | `DOCUMENTS_RECEIVED` | (claimant uploads all) | |
| `UNDER_REVIEW` | `SURVEY_REQUIRED` | `CLAIM_REQUEST_DOCUMENTS` | |
| `SURVEY_COMPLETED` | `PENDING_APPROVAL` | `SURVEY_RECORD` | |
| `UNDER_REVIEW` | `PENDING_APPROVAL` | `CLAIM_PICK_UP` (the assigned reviewer) | |
| `PENDING_APPROVAL` | `APPROVED` | `CLAIM_APPROVE`, within the approval limit | `CLAIM_SETTLED` |
| `UNDER_REVIEW` | `NOT_COVERED` | `CLAIM_REJECT` | `CLAIM_REJECTED` |

### 4.6 Assignment and the claim trail (D7, D8)

**`claim_assignments`**: who is working on the claim, and who was before.

| Column | Type | Notes |
|--------|------|-------|
| `id` | `uuid` PK | |
| `claim_id` | `uuid` FK → `claims` | |
| `assignee_id` | `uuid` FK → `users` | |
| `assignment_role` | `text` FK → `roles` | `REVIEWER`, `SURVEYOR` or `SUPERVISOR` (for approvals above a reviewer's limit); one active person per role |
| `assigned_by` | `uuid` FK → `users` | Same as `assignee_id` when picked up from the queue |
| `assignment_type` | `text` | `PICKED_UP`, `ASSIGNED`, `REASSIGNED` |
| `assigned_at` | `timestamptz` | |
| `ended_at` | `timestamptz` null | Null = still active |
| `end_reason` | `text` null | `RELEASED`, `REASSIGNED`, `COMPLETED`, `USER_DEACTIVATED` |
| `note` | `text` null | Required for `REASSIGNED` |

Partial unique index on (`claim_id`, `assignment_role`) `where ended_at is null`:
at most one active person per role on a claim.

**Who can do what:**
- **Pick up:** staff with `CLAIM_PICK_UP` in the claim's market, only while no one
  holds that role on the claim. The `version` check settles races (D13).
- **Release:** the current assignee gives it back to the queue.
- **Reassign:** only a supervisor (`CLAIM_REASSIGN`) in the claim's market.
  The new assignee must hold that role in that market, and a reason is required.
- **Reassignment in the database:** the old row gets `ended_at` and
  `end_reason = 'REASSIGNED'`, and a new row is inserted. Rows are never overwritten.

**`claim_events`**: the append-only trail. One row for anything that happens to
the claim, written in the same transaction as the change.

| Column | Type | Notes |
|--------|------|-------|
| `id` | `uuid` PK | uuidv7, so rows sort in time order |
| `claim_id` | `uuid` FK → `claims` | |
| `event_type` | `text` | `SUBMITTED`, `STATUS_CHANGED`, `PICKED_UP`, `RELEASED`, `REASSIGNED`, `DOCUMENT_REQUESTED`, `DOCUMENT_UPLOADED`, `SURVEY_SCHEDULED`, `SURVEY_COMPLETED`, `CLAIM_APPROVED`, `APPROVAL_REFUSED_OVER_LIMIT`, `NOTE_ADDED`, `NOTIFICATION_SENT`, `AMOUNT_CHANGED` |
| `actor_id` | `uuid` FK → `users` null | Null for system actions |
| `actor_type` | `text` | `CLAIMANT`, `STAFF`, `SYSTEM` |
| `from_sub_status` / `to_sub_status` | `text` null | For status changes |
| `from_assignee_id` / `to_assignee_id` | `uuid` null | For pick-up, release, reassign |
| `reason` | `text` null | |
| `details` | `jsonb` null | Anything else, e.g. requested document types, amounts, the approval limit applied |
| `visible_to_claimant` | `boolean` | Drives the claimant's timeline |
| `occurred_at` | `timestamptz` | |

Index: (`claim_id`, `occurred_at`). Enforced append-only: the application's
database user gets no `UPDATE` or `DELETE` on this table.

From these two tables you can answer, for any claim:
- The full timeline, from submission to closed.
- Who picked it up and when, and how long each person held it.
- Every reassignment: from whom, to whom, by whom, and why.
- Who approved it, and under which limit.
- Time spent in each sub-status, for SLA reports per market.

### 4.7 Documents, surveys, notes

**`claim_documents`**: `id`, `claim_id`, `document_type` (`PHOTO`, `POLICE_REPORT`,
`REPAIR_QUOTE`, `INVOICE`, `OWNERSHIP_PROOF`, `SURVEY_REPORT`, `OTHER`),
`file_name`, `content_type`, `size_bytes`, `storage_key` (the file itself lives in
object storage, not the database), `checksum_sha256`, `uploaded_by`, `uploaded_at`.

**`document_requests`**: the "additional documents required" step.
`id`, `claim_id`, `document_type`, `instructions`, `requested_by`, `requested_at`,
`due_at`, `fulfilled_document_id` (FK → `claim_documents`, null until uploaded),
`fulfilled_at`, `status` (`OPEN`, `FULFILLED`, `CANCELLED`). When every open
request is fulfilled, the claim moves to `DOCUMENTS_RECEIVED`.

**`claim_surveys`**: surveyor visits.
`id`, `claim_id`, `surveyor_id`, `scheduled_at`, `location`, `completed_at`,
`findings`, `assessed_amount numeric(18,2)`, `report_document_id` (FK → `claim_documents`).

**`claim_notes`**: internal staff notes, never shown to claimants.
`id`, `claim_id`, `author_id`, `body`, `created_at`.

### 4.8 Notifications (D9)

**`notification_templates`**: one English template per event (D17).
`event_code` (`CLAIM_SUBMITTED`, `DOCUMENTS_REQUIRED`, `CLAIM_SETTLED`, `CLAIM_REJECTED`),
`channel` (`EMAIL`), `subject`, `body`. Unique (`event_code`, `channel`).
Placeholders such as the claim number and the amount with its currency are filled in at send time.

**`notifications`**: the outbox, plus a record of what was sent.

| Column | Type | Notes |
|--------|------|-------|
| `id` | `uuid` PK | |
| `claim_id` | `uuid` FK | |
| `recipient_id` | `uuid` FK → `users` | |
| `recipient_email` | `text` | Copied at send time, in case the user's email changes later |
| `event_code` | `text` | |
| `template_id` | `uuid` FK | |
| `status` | `text` | `PENDING`, `SENT`, `FAILED` |
| `attempts` | `smallint` | |
| `next_attempt_at` | `timestamptz` | Retry with back-off |
| `sent_at` | `timestamptz` null | |
| `last_error` | `text` null | |

Index: (`status`, `next_attempt_at`) where `status = 'PENDING'`, for the sender worker.

## 5. Example: one claim's life

1. Claimant picks one of their policies, a motor policy in SG, and submits a
   claim. The service checks the policy is active on the incident date. Claim
   `SG-MOT-2026-000123` is created in `RECEIVED`, with event `SUBMITTED` and
   email `CLAIM_SUBMITTED`.
2. Reviewer A picks it up: assignment `PICKED_UP`, `UNDER_REVIEW`, event `PICKED_UP`.
3. A asks for a police report: `document_requests` row, `DOCUMENTS_REQUESTED`,
   email `DOCUMENTS_REQUIRED`.
4. Claimant uploads it: `claim_documents` row, request fulfilled, `DOCUMENTS_RECEIVED`.
5. A goes on leave; supervisor S reassigns to reviewer B with a reason: A's
   assignment ends `REASSIGNED`, B's row is inserted, event `REASSIGNED`
   (actor S, from A, to B).
6. B sends it for survey; surveyor C records findings and assesses 8,000 SGD.
7. B moves it to `PENDING_APPROVAL` and tries to approve 8,000. The reviewer
   limit is 5,000, so it's refused (event `APPROVAL_REFUSED_OVER_LIMIT`).
8. Supervisor S, with no limit, approves: `approved_amount`, `approved_by` and
   `approved_at` set, `APPROVED` (status `SETTLED`), event `CLAIM_APPROVED`
   (limit applied: none), email `CLAIM_SETTLED`. `closed_at` is set and the
   assignments end with `COMPLETED`.

## 6. Open questions

| # | Question | Why it matters |
|---|----------|----------------|
| Q1 | ~~Which six markets?~~ **Decided:** SG, MY, HK, TH, ID, PH, currency only (D17). | |
| Q2 | ~~One database or one per market?~~ **Decided:** one database for now (D20). | |
| Q3 | ~~Policies: existing system or own table?~~ **Decided:** pre-seeded `policies` table (D15). | |
| Q4 | ~~Who can reassign?~~ **Decided:** supervisors only. | |
| Q5 | ~~Approval limits?~~ **Decided:** yes, per staff role (D16). | |
| Q6 | ~~Settled: approval or payment?~~ **Decided:** approval; payment out of scope (D18). | |
| Q7 | ~~Drafts?~~ **Decided:** out of scope (D14). | |
| Q8 | ~~Sign-up or pre-seeded?~~ **Decided:** claimant and staff accounts are pre-seeded (D19). | |
| Q9 | ~~Limits per role or per person?~~ **Decided:** per staff role, one plain number not tied to a market or currency (D16). | |

All open questions are now decided.
