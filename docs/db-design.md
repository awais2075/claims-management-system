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
| D1 | One `users` table with `user_type` = `CLAIMANT` or `STAFF` (plus one built-in `SYSTEM` user, D21) | One login, one email per person, as requested. Staff-only fields are nullable and enforced with a check constraint. |
| D2 | Staff roles are granted **per market** (`staff_market_roles`). **Restored by D26.** | A person can be a reviewer in SG and MY but nothing in TH. Access checks are always "role + market". |
| D3 | Roles map to **permissions** (`role_permissions`). **Restored by D26.** | Rules like "who can reassign" depend on permissions, not hard-coded role names, so adding a role needs no code change. |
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
| D16 | ~~**Approval limits per staff role** (`approval_limits`): one plain number per role, the same in every market and not tied to a currency.~~ **Decided 2026-12-08; replaced by D28 on 2026-12-10.** | A claim can only be approved by someone whose role limit covers the approved amount. Larger claims wait in `PENDING_APPROVAL` for someone with a higher limit. |
| D17 | **Six markets, each defined only by its currency:** SG (SGD), MY (MYR), HK (HKD), TH (THB), ID (IDR), PH (PHP). No per-market language or time zone. **Decided 2026-12-08.** | Keeps reference data minimal. Emails are in English; times follow each user's own time zone. |
| D18 | **Settled means approved.** `SETTLED` has one sub-status, `APPROVED`; payment is out of scope. **Decided 2026-12-08.** | The "settled" email goes out on approval, and the claim closes then. |
| D19 | **All accounts are pre-seeded**, claimants and staff, with policies. No sign-up. Seed data loads in every environment. **Decided 2026-12-08.** | The seed is the only way users and policies get into the system, so it can't be limited to local and test. |
| D20 | **One database** for all six markets. **Decided 2026-12-08.** | Simplest to run. Every market-specific table already has a `market_code`, so the data could be split by market later without changing the schema. |
| D21 | **Every table has the same four audit columns**: `created_at`, `updated_at`, `created_by`, `updated_by`. A built-in **`SYSTEM` user** is the author of seed data and automatic actions. Other time and person columns are kept only where they mean something different. **Decided 2026-12-08.** | One consistent pattern everywhere, filled in automatically by Spring Data JPA auditing, so no code sets them by hand. Columns such as `assigned_at`, `occurred_at` or `requested_by` would only repeat `created_at` or `created_by`, so they're dropped. |
| D22 | **No email template table.** The four emails are written in the backend code. **Decided 2026-12-08.** | Four fixed English emails don't need a table; changing their wording is a code change. `notifications` keeps the subject actually sent, as a record. |
| D23 | **Claim types and loss causes come from `application.yml`**, not tables. **Decided 2026-12-08.** | Two fixed claim types and a short list of causes don't need tables. The trade-off: the database can't check that a loss cause is valid, so the service does. |
| D24 | **No document request table.** A request is the `DOCUMENTS_REQUIRED` email plus a `DOCUMENT_REQUESTED` event in the trail. **Decided 2026-12-08.** | Documents can be requested by email, and the trail already records what was asked and when. Trade-off: no per-item tracking or due dates, and staff move the claim to `DOCUMENTS_RECEIVED` themselves. |
| D25 | ~~**Keycloak holds sign-in, roles and role-per-market grants.** The role-to-permission mapping is in `application.yml`. Removes `roles`, `permissions`, `role_permissions`, `staff_market_roles` and `users.password_hash`.~~ **Reversed by D26, 2026-12-08.** | Roles and permissions can rely on a third-party identity provider instead of our own tables; we also get sign-in, password reset and sessions without building them. `users` stays, linked by `external_id`, because claims, policies, assignments and audit columns point to it. |
| D26 | **The backend signs people in and holds roles and permissions itself** (back to D2, D3). Users sign in with email and password (BCrypt hash in `users.password_hash`); the backend issues its own signed JWT access token and checks it on every request. Keycloak is removed; `users.external_id` is dropped. **Decided 2026-12-08.** | Keycloak had configuration issues, and there isn't time to work through them. Our own tables are simple, already designed, and enough for pre-seeded accounts. Trade-off: no password reset, MFA or SSO out of the box; add them later or revisit an identity provider. |
| D27 | **The claim trail is published to Kafka** (`claims.events`) through its own outbox, `claim_event_outbox`, filled by a trigger on `claim_events`. A consumer builds the team performance read model, `team_activity`. **Decided 2026-12-10.** | Other systems can follow claims without calling the API, and team performance gets its data from the stream rather than from the claim tables. The trail stays append-only: only the outbox row is marked published. Trade-off: a trigger is less visible than code, but no writer can skip it. |
| D28 | **Approval limits per role and market, in the market's currency** (`approval_limits` keyed by role and market, with `currency_code` checked against the market). A role with no row for a market can't approve there. Replaces D16. **Decided 2026-12-10.** | One plain number meant S$5,000 in Singapore but Rp5,000 (about US$0.30) in Indonesia. Insurers set delegated authority per market in local currency, which also lets each market set its own risk appetite. Each market has one currency, so per market is the same as per currency. Trade-off: one row per role per market to maintain. |
| D29 | **Approval limits set in the app, by supervisors, for roles ranked below theirs** (`roles.authority_rank`, permission `APPROVAL_LIMIT_MANAGE`, history in `approval_limit_changes`; V11). Staff see the limits in their own markets; claimants don't. A supervisor sets the reviewer limit in the markets they supervise, with a reason, never above their own limit and never to "no limit". Nobody changes the limit of their own rank, so the supervisors' limit (none) is still set by migration. Admins can't change limits. **Decided 2026-12-11.** | Assessment feedback: the D28 figures were placeholders the business couldn't change without a developer. Admins manage users, and the design already keeps that apart from approving money (an admin can't give themselves a role), so they don't set limits either. Ranks instead of a fixed "supervisors set reviewers" rule mean a higher role (e.g. Head of Claims) can be added later by migration alone; it's only needed if supervisors are ever given a limit, since claims above every limit would otherwise wait in `PENDING_APPROVAL` for good. Later: four-eyes approval of a change. |

## 3. Entity overview

```mermaid
erDiagram
    markets ||--o{ users : "home market"
    users ||--o{ staff_market_roles : "staff holds"
    markets ||--o{ staff_market_roles : "in market"
    roles ||--o{ staff_market_roles : "role"
    roles ||--o{ role_permissions : "grants"
    permissions ||--o{ role_permissions : ""
    roles ||--o| approval_limits : "limit"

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
    claims ||--o{ claim_surveys : ""
    claims ||--o{ claim_notes : ""
    claims ||--o{ notifications : ""
```

## 4. Tables

Column types are PostgreSQL.

**Audit columns (D21).** Every table, including the lookup tables, has these
four columns. They're left out of the tables below to keep them short.

| Column | Type | Set |
|--------|------|-----|
| `created_at` | `timestamptz not null default now()` | When the row is inserted |
| `updated_at` | `timestamptz not null default now()` | On insert, and on every update |
| `created_by` | `uuid not null` FK → `users` | Who inserted the row |
| `updated_by` | `uuid not null` FK → `users` | Who last changed it |

- The app fills them in automatically through Spring Data JPA auditing
  (`@CreatedDate`, `@LastModifiedDate`, `@CreatedBy`, `@LastModifiedBy` on a
  shared base entity). The "who" is the signed-in user, or the `SYSTEM` user
  when no one is signed in.
- **Seed data** sets all four by `SYSTEM`.
- **Automatic actions**, such as the email worker, are also recorded as
  `SYSTEM`. So every row has an author, and `created_by` is never null.
- On tables that are never updated, like `claim_events`, `updated_*` simply
  equals `created_*`.

**Other time and person columns** stay only where they mean something the
audit columns can't express. For example, a claim's `approved_at` is when it was
approved, which is not when the row was last changed. `ended_at` on an
assignment and `sent_at` on a notification are the same kind of column.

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

**Claim types and loss causes come from configuration, not tables (D23).**
They're defined in the backend's `application.yml` and loaded at startup:

```yaml
claims:
  types:
    MOTOR:
      short-code: MOT            # used in claim numbers: SG-MOT-2026-000123
      loss-causes:
        COLLISION: Collision
        THEFT: Theft of vehicle
        FIRE: Fire
        FLOOD: Flood
        WINDSCREEN: Windscreen damage
        VANDALISM: Vandalism
        THIRD_PARTY_DAMAGE: Third-party damage
    PROPERTY:
      short-code: PRP
      loss-causes:
        FIRE: Fire
        FLOOD: Flood
        STORM: Storm or typhoon
        BURGLARY: Burglary or theft
        WATER_DAMAGE: Water damage
        EARTHQUAKE: Earthquake
        ACCIDENTAL_DAMAGE: Accidental damage
```

- Columns that hold these values (`claim_type`, `loss_cause`) are plain `text`.
  The service checks every value against the configuration before saving.
- `claim_type` also has a database check, `in ('MOTOR', 'PROPERTY')`, because the
  motor and property tables depend on exactly these two values.
- A loss cause can be added in the YAML and takes effect on the next deploy.
  Never remove or rename one that claims already use: old rows would point to a
  value the app no longer knows.

### 4.2 Users, roles, permissions, approval limits

**`users`**: claimants and staff (D1).

| Column | Type | Notes |
|--------|------|-------|
| `id` | `uuid` PK | `default uuidv7()` |
| `user_type` | `text` | `CLAIMANT`, `STAFF` or `SYSTEM` (check) |
| `email` | `text` | Unique, case-insensitive (unique index on `lower(email)`) |
| `password_hash` | `text` null | BCrypt hash of the sign-in password (D26). Null for the `SYSTEM` user (check) |
| `full_name` | `text` | |
| `phone` | `text` null | E.164 format |
| `home_market` | `char(2)` FK → `markets` | Claimant: where they hold policies. Staff: where they're based |
| `employee_code` | `text` null | Staff only; unique |
| `status` | `text` | `ACTIVE`, `INACTIVE`, `LOCKED` |
| `last_login_at` | `timestamptz` null | |
| `token_version` | `integer` default 0 | Written into each access token (`ver`); bumped on password change, so older tokens stop working (V9; review 2026-12-11, F7) |

Check: `user_type = 'STAFF'` if and only if `employee_code is not null`.

**The `SYSTEM` user:** exactly one row with `user_type = 'SYSTEM'` and a fixed id
(`00000000-0000-0000-0000-000000000001`), created by the first migration. It has
no password and can't sign in. It's the `created_by` and `updated_by` for seed
data and automatic actions (D21), including its own row.

**`roles`**: `REVIEWER`, `SURVEYOR`, `SUPERVISOR`, `ADMIN` (code PK, name, description,
`authority_rank`). Claimants have no role row; `user_type = 'CLAIMANT'` is enough.
`authority_rank` (`smallint` null, V11, D29) orders the approving roles: REVIEWER 10,
SUPERVISOR 20; null for roles that don't approve. A role may set approval limits only
for roles ranked below it.

**`staff_market_roles`**: which staff member holds which role in which market (D2).

| Column | Type | Notes |
|--------|------|-------|
| `user_id` | `uuid` FK → `users` | Must be a `STAFF` user (trigger) |
| `market_code` | `char(2)` FK → `markets` | |
| `role_code` | `text` FK → `roles` | |
| | | PK (`user_id`, `market_code`, `role_code`) |

**`permissions`** and **`role_permissions`** (D3). Code checks permissions, never role names. Starting set:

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
| `APPROVAL_LIMIT_MANAGE` (limits of lower-ranked roles, V11, D29) | | | ✓ | |

A check is always "permission + market": a reviewer in SG has the reviewer
permissions on SG claims only.

**Sign-in and tokens (D26).** `POST /api/auth/login` checks the email and password
against `password_hash` through Spring Security (`AuthenticationManager` with a
`DaoAuthenticationProvider` and a `UserDetailsService` over `users`; inactive and
locked accounts are refused) and returns a JWT access token signed by the backend
(HS256, 1 hour by default). Its subject is the `users.id`; its `roles` claim is
`CLAIMANT` for claimants, or one `{MARKET}_{ROLE}` per `staff_market_roles` row for
staff, e.g. `SG_REVIEWER`. Every other call sends it as `Authorization: Bearer`,
and the backend checks its signature, issuer and expiry. Role changes take effect
at the next sign-in.

**`approval_limits`**: the most each staff role can approve in each market, in
the market's currency (D28, V8; replaced D16's one plain number per role).

| Column | Type | Notes |
|--------|------|-------|
| `role_code` | `text` PK, FK → `roles` | Staff roles with `CLAIM_APPROVE` only |
| `market_code` | `char(2)` PK, FK → `markets` | |
| `currency_code` | `char(3) not null` | FK (`market_code`, `currency_code`) → `markets`: always the market's currency |
| `max_amount` | `numeric(18,2)` null | In `currency_code`. Null means no upper limit |

A role with no row for a market can't approve there. Seed (about S$5,000 each,
rounded). These are starting figures: supervisors change the reviewer limit in
their markets in the app, and each change is kept (D29, below):

| Market | REVIEWER | SUPERVISOR |
|--------|---------:|-----------:|
| SG | 5,000 SGD | no limit |
| MY | 17,000 MYR | no limit |
| HK | 30,000 HKD | no limit |
| TH | 130,000 THB | no limit |
| ID | 60,000,000 IDR | no limit |
| PH | 220,000 PHP | no limit |

**How approval works:**
- A reviewer who finishes reviewing moves the claim to `PENDING_APPROVAL`.
- To approve, the person needs `CLAIM_APPROVE` in the claim's market (through
  their role there), and the claim's `approved_amount` must be at or below that
  role's limit for the claim's market. If they hold several roles in that market,
  the highest limit counts. A limit whose currency isn't the claim's is never
  applied.
- If the amount is above their limit, approval is refused and the claim stays in
  `PENDING_APPROVAL` for someone with a higher limit. A supervisor can reassign
  it to that person.
- The limit applied is copied into the `CLAIM_APPROVED` event's `details`. The
  trail then shows which limit allowed the approval, even if limits change later.

**Changing a limit (D29, V11):** `PUT /api/approval-limits/{market}/{role}` with
`maxAmount` and `reason`. It needs `APPROVAL_LIMIT_MANAGE` in the market, the role
must rank below the highest role the person holds there, and the amount must be
positive and not above the person's own limit. So a supervisor sets the reviewer
limit in their markets; nobody sets the supervisors'. The row is locked while it
changes, and each change is written to `approval_limit_changes`:

| Column | Type | Notes |
|--------|------|-------|
| `id` | `uuid` PK | `default uuidv7()` |
| `role_code` | `text` FK → `roles` | |
| `market_code` | `char(2)` FK → `markets` | |
| `currency_code` | `char(3)` | FK (`market_code`, `currency_code`) → `markets` |
| `old_max_amount` | `numeric(18,2)` null | Null: no limit, or no row before |
| `new_max_amount` | `numeric(18,2) not null` | Positive (check) |
| `reason` | `text not null` | |
| `created_at`, `created_by` | | When, and who made the change |

Rows are only ever inserted. Index on (`market_code`, `role_code`, `created_at desc`).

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
| `claim_type` | `text` | `MOTOR` or `PROPERTY` (check; from configuration, D23) |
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

**Seeding (D19):** all accounts are pre-seeded; there is no sign-up. Flyway inserts
the `users` rows with their password hashes, the staff role grants
(`staff_market_roles`), policies, vehicles and properties in each market, and the
approval limits. Roles, permissions and their mapping are reference data.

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
| `claim_type` | `text` | Copied from the policy |
| `loss_cause` | `text` | Must be one of the configured loss causes for `claim_type` (checked by the service, D23) |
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
| `closed_at` | `timestamptz` null | Set when settled (approved), rejected or withdrawn |
| `version` | `int` | Optimistic locking (D13) |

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
(`claimant_id`, `created_at desc`) for "my claims" (a claim's `created_at` is its submission time, since there are no drafts); (`policy_id`, `incident_at`)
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
text comes from the email wording in the code, not the sub-status name.

**`claim_status_transitions`**: the only moves the system allows. Creating a
claim isn't a transition: it always starts in `RECEIVED`, and the
`CLAIM_SUBMITTED` email is sent then.

| Column | Type | Notes |
|--------|------|-------|
| `from_sub_status` | `text` FK | |
| `to_sub_status` | `text` FK | |
| `required_permission` | `text` null FK → `permissions` | Null when the claimant does it (withdraw, upload) |
| `notification_event` | `text` null | e.g. `DOCUMENTS_REQUIRED`; creates a notification when set |
| `requires_reason` | `boolean` | Rejection, reassignment and similar moves must say why |
| | | PK (`from_sub_status`, `to_sub_status`) |

Example rows (the full list of 46 moves is in `backend/src/main/resources/db/seed/V2__reference_data.sql`):

| From | To | Permission | Email |
|------|----|-----------|-------|
| `RECEIVED` | `UNDER_REVIEW` | `CLAIM_PICK_UP` | |
| `UNDER_REVIEW` | `DOCUMENTS_REQUESTED` | `CLAIM_REQUEST_DOCUMENTS` | `DOCUMENTS_REQUIRED` |
| `DOCUMENTS_REQUESTED` | `DOCUMENTS_RECEIVED` | `CLAIM_REQUEST_DOCUMENTS` (staff confirm everything asked for has arrived) | |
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
| `assignment_type` | `text` | `PICKED_UP`, `ASSIGNED`, `REASSIGNED` |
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
- **Reading an assignment row:** `created_by` is who made the assignment (the
  assignee themselves when picked up from the queue), and `created_at` is when.
  `updated_by` on an ended row is who ended it, for example the supervisor who
  reassigned it.

**`claim_events`**: the append-only trail. One row for anything that happens to
the claim, written in the same transaction as the change.

| Column | Type | Notes |
|--------|------|-------|
| `id` | `uuid` PK | uuidv7, so rows sort in time order |
| `claim_id` | `uuid` FK → `claims` | |
| `event_type` | `text` | `SUBMITTED`, `STATUS_CHANGED`, `PICKED_UP`, `RELEASED`, `REASSIGNED`, `DOCUMENT_REQUESTED`, `DOCUMENT_UPLOADED`, `SURVEY_SCHEDULED`, `SURVEY_COMPLETED`, `CLAIM_APPROVED`, `APPROVAL_REFUSED_OVER_LIMIT`, `NOTE_ADDED`, `NOTIFICATION_SENT`, `AMOUNT_CHANGED` |
| `from_sub_status` / `to_sub_status` | `text` null | For status changes |
| `from_assignee_id` / `to_assignee_id` | `uuid` null | For pick-up, release, reassign |
| `reason` | `text` null | |
| `details` | `jsonb` null | Anything else, e.g. requested document types, amounts, the approval limit applied |
| `visible_to_claimant` | `boolean` | Drives the claimant's timeline |

Who did it and when are `created_by` and `created_at`; the actor's `user_type`
tells whether it was the claimant, staff or the system.

Index: (`claim_id`, `created_at`). Enforced append-only: the application's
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
object storage, not the database), `checksum_sha256`. The uploader and upload time
are `created_by` and `created_at`.

**Requesting more documents: no table (D24).** Staff write what's needed, for
example "Please upload the police report by Friday". The app then:
- sends the `DOCUMENTS_REQUIRED` email with that text;
- records a `DOCUMENT_REQUESTED` event in `claim_events`, with the text in
  `details` and `visible_to_claimant = true`;
- moves the claim to `DOCUMENTS_REQUESTED`.

The claimant's uploads are `claim_documents` rows. Staff check them and move the
claim to `DOCUMENTS_RECEIVED` themselves; nothing tracks individual requested items
or due dates.

**`claim_surveys`**: surveyor visits.
`id`, `claim_id`, `surveyor_id`, `scheduled_at`, `location`, `completed_at`,
`findings`, `assessed_amount numeric(18,2)`, `report_document_id` (FK → `claim_documents`).

**`claim_notes`**: internal staff notes, never shown to claimants.
`id`, `claim_id`, `body`. The author is `created_by`.

### 4.8 Notifications (D9)

**No email template table (D22).** The four emails (`CLAIM_SUBMITTED`,
`DOCUMENTS_REQUIRED`, `CLAIM_SETTLED`, `CLAIM_REJECTED`) are written in English
in the backend code. The claim number, and the amount with its currency, are
filled in when each email is sent.

**`notifications`**: the outbox, plus a record of what was sent.

| Column | Type | Notes |
|--------|------|-------|
| `id` | `uuid` PK | |
| `claim_id` | `uuid` FK | |
| `recipient_id` | `uuid` FK → `users` | |
| `recipient_email` | `text` | Copied at send time, in case the user's email changes later |
| `event_code` | `text` | `CLAIM_SUBMITTED`, `DOCUMENTS_REQUIRED`, `CLAIM_SETTLED`, `CLAIM_REJECTED` |
| `subject` | `text` | The subject line actually sent, kept as a record |
| `status` | `text` | `PENDING` (in the outbox), `PUBLISHED` (handed to Kafka), `SENT`, `FAILED` (V6) |
| `attempts` | `smallint` | |
| `next_attempt_at` | `timestamptz` | Retry with back-off |
| `sent_at` | `timestamptz` null | |
| `published_at` | `timestamptz` null | When the email was handed to Kafka (V6) |
| `last_error` | `text` null | |

Index: (`status`, `next_attempt_at`) where `status = 'PENDING'`, for the relay.

**Delivery through Kafka.** The table stays the outbox (D9). A relay publishes
due rows to the topic `claims.notifications.email`, keyed by claim, and marks them
`PUBLISHED`. A consumer sends the email and marks it `SENT`. Failed sends are
retried on delayed retry topics (1, 2, 4, 8 minutes), then the message goes to a
dead-letter topic and the row is marked `FAILED`. While Kafka is down, rows
stay `PENDING`, so nothing is lost.

**Several app instances.** The relay claims one due row at a time with
`SELECT … FOR UPDATE SKIP LOCKED` (`NotificationRepository.lockNextDue`). It
publishes the row and marks it `PUBLISHED` in that same transaction, so each
instance takes different rows, and a Kafka failure rolls back to `PENDING`. The
consumer reads the row with `SELECT … FOR UPDATE` before sending, so a duplicate
message waits, then sees `SENT` and skips. The direct sender claims rows the
same way. Delivery is at-least-once: a crash after the mail server accepted an
email but before `SENT` is committed sends it again.

### 4.9 Claim event stream (D27, V7)

**`claim_event_outbox`**: which trail events still have to go to `claims.events`.

| Column | Type | Notes |
|--------|------|-------|
| `event_id` | `uuid` PK, FK → `claim_events` | One row per trail event |
| `claim_id` | `uuid not null` FK → `claims` | The relay works a claim at a time |
| `published_at` | `timestamptz` | Null until published |

- A trigger on `claim_events` (`AFTER INSERT`) adds the row in the same
  transaction, so no writer can forget it. The trail itself is never updated
  (D7); only this row is.
- The migration added rows for all earlier events, so consumers can build their
  views from the whole history.
- Index: (`claim_id`, `created_at`) where `published_at is null`, for the relay.

**Publishing.** The relay picks claims with unpublished events, oldest first.
For each it takes `pg_try_advisory_xact_lock` on the claim id; if another
instance holds it, the claim is skipped. It sends the claim's unpublished events
in trail order, keyed by claim id, then sets `published_at`, all in one
transaction. If Kafka fails, everything rolls back and the claim is retried from
its first unpublished event; events sent twice are ignored by consumers (by
event id).

**`team_activity`**: the team performance read model. Written only by the
consumer of `claims.events`, from the message alone.

| Column | Type | Notes |
|--------|------|-------|
| `event_id` | `uuid` | PK with `staff_id`: a redelivered event changes nothing |
| `staff_id` | `uuid not null` | The person the fact is about |
| `claim_id` | `uuid not null` | |
| `market_code` | `char(2) not null` | |
| `activity` | `text not null` | `STARTED` (picked up, or given it by a reassignment), `HANDED_OFF` (released, or reassigned away), `APPROVED`, `REJECTED`, `REFUSED_OVER_LIMIT` (tried to approve above their limit) (`REFUSED_OVER_LIMIT` added by V10; V7 had the first four) |
| `occurred_at` | `timestamptz not null` | When the event happened |

- No foreign keys: it stands in for a separate reporting store.
- Figures (counts, average time from first `STARTED` to a decision) are
  computed when read, so the order events arrive in doesn't matter.
- Index: (`market_code`, `occurred_at`).

## 5. Example: one claim's life

1. Claimant picks one of their policies, a motor policy in SG, and submits a
   claim. The service checks the policy is active on the incident date. Claim
   `SG-MOT-2026-000123` is created in `RECEIVED`, with event `SUBMITTED` and
   email `CLAIM_SUBMITTED`.
2. Reviewer A picks it up: assignment `PICKED_UP`, `UNDER_REVIEW`, event `PICKED_UP`.
3. A asks for a police report: event `DOCUMENT_REQUESTED` with the request text,
   `DOCUMENTS_REQUESTED`, email `DOCUMENTS_REQUIRED`.
4. Claimant uploads it: `claim_documents` row, event `DOCUMENT_UPLOADED`. A checks
   it and moves the claim to `DOCUMENTS_RECEIVED`.
5. A goes on leave; supervisor S reassigns to reviewer B with a reason: A's
   assignment ends `REASSIGNED`, B's row is inserted, event `REASSIGNED`
   (actor S, from A, to B).
6. B sends it for survey; surveyor C records findings and assesses 8,000 SGD.
7. B moves it to `PENDING_APPROVAL` and tries to approve 8,000 SGD. The SG
   reviewer limit is 5,000 SGD, so it's refused (event `APPROVAL_REFUSED_OVER_LIMIT`).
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
| Q5 | ~~Approval limits?~~ **Decided:** yes, per staff role (D16), then per role and market in local currency (D28), set in the app by supervisors for reviewers (D29). | |
| Q6 | ~~Settled: approval or payment?~~ **Decided:** approval; payment out of scope (D18). | |
| Q7 | ~~Drafts?~~ **Decided:** out of scope (D14). | |
| Q8 | ~~Sign-up or pre-seeded?~~ **Decided:** claimant and staff accounts are pre-seeded (D19). | |
| Q9 | ~~Limits per role or per person?~~ **Decided:** per staff role, one plain number not tied to a market or currency (D16). | |

All open questions are now decided.
