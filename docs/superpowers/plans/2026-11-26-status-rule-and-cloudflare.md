# Status rule (green / yellow / red) and Cloudflare — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** One status rule for every provider (UP green, WARNING yellow, DOWN red; no SLEEPING / PRESENT), then a Cloudflare provider built on it.

**Architecture:** Part 1 changes the status model end to end (enum, history rule, reports, Google mapping, screens). Part 2 adds `provider/cloudflare/` beside `provider/google/`, the same shape: a status-page reader (layer 1), validation, inventory and layer 2 in the provider class, tested against a fake HTTP server.

**Tech Stack:** Java 21, Spring Boot 4.1, Jackson 3 (`JsonNode.asString()`), Flyway, JUnit 6 + AssertJ; React 19, TypeScript, Tailwind 4, Vitest + Testing Library, i18next.

**Spec:** [docs/superpowers/specs/2026-11-26-status-rule-and-cloudflare-design.md](../specs/2026-11-26-status-rule-and-cloudflare-design.md)

## Global Constraints

- Statuses: `UP`, `WARNING`, `DOWN` (plus `CHECKING`, screen only). `SLEEPING` and `PRESENT` removed everywhere.
- Red = anything that keeps the project from working normally; yellow = a warning, still working; green = all fine.
- Errors in the monitored application's own code never change a status (Worker exceptions, failed builds).
- Downtime (`downSince`, "was down for") is only about `DOWN`.
- A status page that does not answer skips layer 1 on that check; it never turns a row red or yellow.
- Cloudflare tokens: one account only, Read permissions only; Ward refuses anything else, naming it.
- Code, comments, docs and message keys in English; every user text in `messages*.properties` / `en.json` + `pt-BR.json`.
- Docs (READMEs, `.svg` diagrams from `docs/generators`) updated in the same task as the code they describe.
- Checks: backend `./mvnw -q test`; frontend `npm test`, `./node_modules/.bin/tsc -b`, `npm run lint`.
- Git: branch `feature/more-providers`; **one commit per part** (Part 1 after Task 4, Part 2 after Task 9; Leony, 2026-11-26); never push.
- Execution: in this session, task by task, asking Leony before each next task.

## Review Focus

1. A product going UP → WARNING → DOWN → WARNING → UP in consecutive runs: exactly one event per change, downtime only across the DOWN stretch, "was down for" on the DOWN → WARNING step.
2. Old history rows with `SLEEPING` / `PRESENT` after migration V7: the first run after the upgrade records nothing new for a product that is still UP.
3. Cloud Run mid-deploy (`reconciling: true`, created ≠ ready revision) must stay UP, not WARNING.
4. A Cloudflare token with one Edit permission among many Read ones must be refused, naming that permission.
5. Cloudflare's status page with a location component in `major_outage` (e.g. a data centre) must not turn a product red.

---

## Part 1 — the status rule

### Task 1: Status model, history rule and reports (backend)

**Files:**
- Modify: `backend/src/main/java/com/leonycosta/ward/provider/ProductStatus.java`
- Modify: `backend/src/main/java/com/leonycosta/ward/check/{Change,ProductState,StatusRule,CheckService,StatusLookup}.java`
- Modify: `backend/src/main/java/com/leonycosta/ward/project/dto/ProductResponse.java` (comment)
- Modify: `backend/src/main/java/com/leonycosta/ward/alert/{AlertText,ReportLine}.java`
- Create: `backend/src/main/resources/db/migration/V7__three_statuses.sql`
- Modify: `backend/src/main/resources/messages.properties`, `messages_pt_BR.properties`
- Test: `backend/src/test/java/com/leonycosta/ward/check/{StatusRuleTest,CheckServiceTest}.java`, `alert/AlertTextTest.java`

**Interfaces:**
- Produces: `enum ProductStatus { UP, WARNING, DOWN; boolean down(); boolean warning(); }`
- Produces: `enum Change { NONE, WENT_DOWN, CAME_BACK, WARNED, CLEARED }`
- Produces: `ProductState(ProductStatus status, Detail detail, Instant checkedAt, Instant downSince, ProductStatus lastRecorded)` — `lastRecorded` replaces `Boolean lastRecordedDown` (null = nothing recorded yet); `ProductState.initial(ProductStatus lastRecorded, Instant downSince)`.

- [ ] **Step 1: Write the failing tests** in `StatusRuleTest`:
  - `upToWarningIsWarnedAndRecorded`: lastRecorded UP, report WARNING → `Change.WARNED`, record `WARNING`, `downSince` null.
  - `warningToUpIsCleared`: lastRecorded WARNING, report UP → `CLEARED`, record `UP`.
  - `downToWarningCameBackWithDowntime`: lastRecorded DOWN, downSince 10:00, report WARNING at 10:30 → `CAME_BACK`, record `WARNING`, `downFor` 30 min.
  - `warningToDownWentDown`: lastRecorded WARNING, report DOWN → `WENT_DOWN`, `downSince` = at.
  - `sameWarningRecordsNothing`: lastRecorded WARNING, report WARNING → `NONE`, no record.
  - `firstRecordWarningIsNotNews`: lastRecorded null, report WARNING → record `WARNING`, `NONE`.
  - Existing tests adapted from `lastRecordedDown` to `lastRecorded`.
  - `AlertTextTest`: a WARNED line renders `⚠ Cloud Run · {detail}` and the title `Pack — Cloud Run has a warning`; a CLEARED line, title `Pack — Cloud Run: warning cleared`; two warnings and no down → title `Pack — 2 warnings`; down + warning → `Pack — 1 down`; the `sleeping` / `present` lines no longer exist.
  - `CheckServiceTest`: a run whose only change is WARNED sends the CHANGES report.
- [ ] **Step 2: Run** `./mvnw -q test -Dtest='StatusRuleTest,AlertTextTest,CheckServiceTest'` — Expected: compile errors / failures on the new names.
- [ ] **Step 3: Implement.** `StatusRule.decide` rule (only the "not down" branch changes):
  ```
  last DOWN:  lastRecorded == DOWN → NONE, keep downSince ; else WENT_DOWN, record DOWN, downSince = at
  last not DOWN:
    lastRecorded == DOWN          → CAME_BACK, record last.status, downFor = at - downSince
    lastRecorded == null          → NONE, record last.status
    lastRecorded != last.status   → WARNED if last is WARNING, else CLEARED; record last.status
    otherwise                     → NONE, no record
  ```
  `CheckService` builds `ProductState.initial(event.getStatus(), down ? occurredAt : null)` from the last event. `AlertText`: line order DOWN, WARNING, UP; single-change titles `report.title.component-warning` / `report.title.component-cleared`; summary title `report.title.warnings` (`{0} — {1} warnings` / `{0} — {1} avisos`) when no product is down and some are WARNING; line key `report.line.warning` (`⚠ {0} · {1}`). Remove `report.line.sleeping` / `report.line.present`. `V7__three_statuses.sql`: `UPDATE status_event SET status = 'UP' WHERE status IN ('SLEEPING', 'PRESENT');` with a comment.
- [ ] **Step 4: Run** `./mvnw -q test` — Expected: all pass (≈ 268).
- [ ] **Step 5: Commit** (as agreed at the handoff).

### Task 2: Google mapped to the rule

**Files:**
- Modify: `backend/src/main/java/com/leonycosta/ward/provider/google/{GoogleStatusPage,GoogleCloudProvider}.java`
- Modify: `messages.properties`, `messages_pt_BR.properties` (`detail.run-revision-failed`, `detail.provider-notice`)
- Test: `backend/src/test/java/com/leonycosta/ward/provider/google/GoogleCloudProviderTest.java`

**Interfaces:**
- Consumes: `ProductStatus.WARNING` (Task 1).
- Produces: `GoogleStatusPage.Incident(Set<String> products, Set<String> locations, String description, boolean outage)`; `incident(...)` returns the most severe match (an outage before a notice).

- [ ] **Step 1: Failing tests:**
  - `anInformationIncidentIsAWarning`: open `SERVICE_INFORMATION` on Cloud Run in the service's region → Run `WARNING`, detail `detail.provider-notice` with the description; layer 2 still read (billing called).
  - `anOutageWinsOverANotice`: one INFORMATION and one OUTAGE on the same product → `DOWN`.
  - `aNoticeDoesNotHideALayer2Red`: INFORMATION on Run + billing off → `DOWN` `detail.billing-off`.
  - `aFailedNewRevisionIsAWarning`: service `terminalCondition` succeeded, `reconciling` false, `latestCreatedRevision` ≠ `latestReadyRevision` → `WARNING`, `detail.run-revision-failed` [service, created revision].
  - `aDeployInProgressIsUp`: same but `reconciling: true` → `UP`.
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=GoogleCloudProviderTest` — Expected: FAIL.
- [ ] **Step 3: Implement.** `HURTS` becomes outage = {`SERVICE_DISRUPTION`, `SERVICE_OUTAGE`}, notice = {`SERVICE_INFORMATION`}. In `inspect`: outage → DOWN and skip layer 2 (as today); notice → run layer 2, and if layer 2 is UP the product becomes `WARNING` with the notice; layer 2 red wins. Cloud Run as in the tests.
- [ ] **Step 4: Run** `./mvnw -q test` — Expected: all pass.
- [ ] **Step 5: Commit** (as agreed).

### Task 3: Screens with three colours

**Files:**
- Modify: `frontend/src/api/types.ts`, `frontend/src/styles.css` (`--color-warn: #ffd166`), `components/{StatusMark,ProductRow,ProviderBox,status,Totals}.tsx|ts`, `pages/Dashboard.tsx`, `i18n/{en,pt-BR}.json`, `test/data.ts`
- Test: `components/{status.test.ts,ProjectCard.test.tsx}`, `pages/Dashboard.test.tsx`

**Interfaces:**
- Produces: `type ProductStatus = 'UP' | 'WARNING' | 'DOWN' | 'CHECKING'`
- Produces: `providerTone(provider: Provider): 'up' | 'warn' | 'neutral'` (replaces `providerUp`); `totals(projects): { up: number; warning: number; down: number }`; `projectSummary` → `'N down'` (bad) / `'N warnings'` (warn, new tone) / `'all up'` / `'checking'` / `'nothing to check'`.

- [ ] **Step 1: Failing tests:**
  - `status.test.ts`: `providerTone` → 'up' all UP; 'warn' with a WARNING and no DOWN; 'neutral' with a DOWN, a CHECKING, unreachable, unread or empty. `projectSummary` with one WARNING → `{ text: '1 warning', tone: 'warn' }`; DOWN + WARNING → `'1 down'`. `totals` counts warnings apart.
  - `ProjectCard.test.tsx`: a WARNING row shows `warning` (pt `aviso`) with the detail on hover; a box with a WARNING has `data-tone="warn"`; every product is a row (no "+ N more" button).
  - `Dashboard.test.tsx`: the summary shows `1 warning`; the legend lists up / warning / down / checking.
- [ ] **Step 2: Run** `npm test` — Expected: FAIL.
- [ ] **Step 3: Implement.** Remove `SLEEPING` / `PRESENT` styles, cases, legend entries and the `OtherProducts` fold; the box uses `data-tone` (`up` green border, `warn` yellow border + label, else neutral) instead of `data-up`; yellow everywhere uses the `warn` token. Check the yellow's contrast on `night`.
- [ ] **Step 4: Run** `npm test`, `./node_modules/.bin/tsc -b`, `npm run lint` — Expected: all pass, no warnings.
- [ ] **Step 5: Commit** (as agreed).

### Task 4: Documents for Part 1

**Files:** `README.md` ("How a provider is checked": the three colours, what makes each, Google's mapping), `backend/README.md` (reading in layers, report lines), `frontend/README.md` (Look: colour table with `warn`; Rows; Boxes; no fold), regenerate `backend/docs/flow.svg` / `frontend/docs/*.svg` where their generators mention SLEEPING / PRESENT / the fold.

- [ ] **Step 1:** `grep -rn "SLEEPING\|PRESENT\|sleeping\|exists (no status\|+ 2 more" README.md backend/README.md frontend/README.md backend/docs/generators frontend/docs/generators` — Expected after the edits: nothing.
- [ ] **Step 2:** Edit, run the generators that changed, look at each regenerated `.svg`.
- [ ] **Step 3: Commit** (as agreed).

## Part 2 — Cloudflare

### Task 5: Layer 1 — Cloudflare's status page

**Files:**
- Create: `backend/src/main/java/com/leonycosta/ward/provider/cloudflare/CloudflareStatusPage.java`
- Test: `backend/src/test/java/com/leonycosta/ward/provider/cloudflare/CloudflareStatusPageTest.java`
- Modify: `application.properties` (`ward.cloudflare.status-url=https://www.cloudflarestatus.com`)

**Interfaces:**
- Produces: `final class CloudflareStatusPage(String baseUrl, RestClient http, Clock clock)`; `Optional<Notice> notice(String component)`; `record Notice(ProductStatus status, String description)` (status DOWN or WARNING). Reads `{baseUrl}/api/v2/summary.json`, cache 1 min, failure → empty + warning log, retried next check.

- [ ] **Step 1: Failing tests** (fake server returning a Statuspage `summary.json`):
  - component "Workers" `major_outage` → DOWN; `partial_outage` → DOWN; `degraded_performance` → WARNING; `under_maintenance` → WARNING; `operational` → empty.
  - unresolved incident impact `critical` listing component "Workers" while the component is `operational` → DOWN; impact `minor` → WARNING; resolved incident → empty.
  - a location component ("São Paulo, Brazil - (GRU)") in `major_outage` → empty for "Workers".
  - page answers 500 → empty; a second call within a minute does not hit the server again.
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=CloudflareStatusPageTest` — Expected: FAIL (class missing).
- [ ] **Step 3: Implement** (component matched by exact name; the most severe of component status and open incidents wins).
- [ ] **Step 4: Run** the test — Expected: PASS.
- [ ] **Step 5: Commit** (as agreed).

### Task 6: The token — validation

**Files:**
- Create: `provider/cloudflare/{CloudflareProvider,CloudflareEndpoints,CloudflareProducts}.java`
- Modify: `application.properties` (`ward.cloudflare.api-url=https://api.cloudflare.com/client/v4`), `messages*.properties` (`key.cloudflare-*`)
- Test: `backend/src/test/java/com/leonycosta/ward/provider/cloudflare/CloudflareProviderTest.java` (fake API server, like `GoogleCloudProviderTest`)

**Interfaces:**
- Produces: `@Component CloudflareProvider implements Provider` — `key()` "cloudflare", `name()` "Cloudflare", `needsCredentials()` true, `validate(String token)`.
- Produces: `CloudflareProducts.Product(String key, String name, String statusComponent)` for workers ("Workers"), pages ("Pages"), r2 ("R2"), d1 ("D1"), kv ("Workers KV").
- Produces: `CloudflareProducts.REQUIRED`: the Read permission names of the spec, each with the label shown to the person.

- [ ] **Step 1: Failing tests:**
  - `aReadOnlyTokenForOneAccountIsValid`: verify active, one account, policies all Read and complete → valid, account "Pack · ward-reader".
  - `anInactiveTokenIsRefused` → `key.cloudflare-inactive`.
  - `aTokenForTwoAccountsIsRefused` → `key.cloudflare-one-account`.
  - `anEditPermissionIsRefusedByName`: policies include "Workers Scripts Write" → `key.cloudflare-can-write` ["Workers Scripts Write"].
  - `aMissingPermissionIsNamed`: no "D1 Read" → `key.cloudflare-missing` ["D1 Read"].
  - `policiesThatCannotBeReadAreRefused`: policies call 403 → `key.cloudflare-cannot-confirm` (needs "Account API Tokens Read").
  - `theTokenIsNeverLogged`: the token string does not appear in the captured log.
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=CloudflareProviderTest` — Expected: FAIL.
- [ ] **Step 3: Implement.** Confirm against Cloudflare's API docs which verify / token-details endpoints apply to account-owned vs user tokens, and use those (the fake server mirrors them). `inspect` throws `UnsupportedOperationException` until Task 7.
- [ ] **Step 4: Run** — Expected: PASS; `./mvnw -q test` all pass.
- [ ] **Step 5: Commit** (as agreed).

### Task 7: The project's resources, inventory and layer 2

**Files:**
- Create: `backend/src/main/resources/db/migration/V8__provider_resources.sql` (`project_provider.resources` JSONB, null for providers that do not use it)
- Modify: `provider/{Provider,Validation,ProviderConnection}.java`, `project/` (request/response DTOs and service for the chosen resources), `provider/cloudflare/CloudflareProvider.java`, `messages*.properties` (`detail.cloudflare-*`)
- Test: `CloudflareProviderTest.java`, `project/ProjectControllerTest` (or the existing project API test)

**Interfaces:**
- Produces: `Validation(String account, List<Detail> problems, Map<String, List<String>> resources)` — for Cloudflare, the account's resources by product key (empty map for Google); `ProviderConnection` gains `Map<String, List<String>> resources` (the ticked ones).
- Produces: the project API accepts and returns, per Cloudflare connection, `resources: { "workers": ["pack-loja"], … }`; saving a Cloudflare connection with nothing ticked → 400 `key.cloudflare-choose-resources`.
- Consumes: `CloudflareStatusPage.notice` (Task 5), `CloudflareProducts` (Task 6).
- Produces: `inspect(ProviderConnection)` → one `ProductReport` per product with ticked resources, in the order workers, pages, r2, d1, kv.

- [ ] **Step 1: Failing tests** (one per row of the spec's layer-2 tables, plus):
  - validate lists the account's resources by product (2 Workers, 1 bucket → `{workers: [a, b], r2: [bucket]}`).
  - the project API stores and returns the ticked resources; nothing ticked → 400.
  - inventory: account with Workers a, b and bucket x; ticked only workers [a] → one product workers [a]; no R2 row.
  - a ticked Worker deleted from the account → workers DOWN `detail.cloudflare-gone` [a].
  - layer 1 DOWN on "Workers" → workers DOWN `detail.provider-incident`, layer 2 not called; layer 1 WARNING + layer 2 UP → WARNING; layer 1 WARNING + layer 2 DOWN → DOWN.
  - Workers: no deployment → DOWN; custom domain inactive → DOWN; certificate expired → DOWN; certificate expiring in 10 days → WARNING; free plan at 100,000 requests today → DOWN; at 85,000 → WARNING; 40 % of invocations `scriptThrewException` → still UP.
  - Pages, R2, D1, KV: each DOWN and WARNING case of the spec table; a limit that cannot be read (403) → that check skipped, product UP.
- [ ] **Step 2: Run** — Expected: FAIL.
- [ ] **Step 3: Implement.** Confirm each endpoint and the free-plan detection against the API docs; where the plan cannot be read with Read permissions, skip the usage checks (spec). The token is only in memory for the run.
- [ ] **Step 4: Run** `./mvnw -q test` — Expected: all pass.
- [ ] **Step 5: Commit** (as agreed).

### Task 8: Cloudflare on the screens

**Files:**
- Modify: `frontend/src/components/{keys.ts,KeyInstructions.tsx,ProviderKeyGuide.tsx}`, `pages/GetAKey.tsx`, `i18n/{en,pt-BR}.json`
- Test: `pages/GetAKey.test.tsx`, `components/ProjectModal.test.tsx`

**Interfaces:**
- Produces: `hasKeyInstructions('cloudflare') === true`; `hasCli(provider): boolean` in `keys.ts` (false for cloudflare).

- [ ] **Step 1: Failing tests:**
  - GetAKey: providers `[google-cloud, cloudflare]` → both buttons choosable, only "Neon soon"; choosing Cloudflare shows the list "In the Cloudflare dashboard" with its steps naming each Read permission, and **no** "With …" CLI heading or list.
  - ProjectModal: "+ Provider → Cloudflare" shows the Cloudflare guide with the token field and "Check key"; after a valid check, the account's resources by product with checkboxes; saving sends the ticked ones; nothing ticked → save disabled with the reason; editing shows the saved choice ticked.
- [ ] **Step 2: Run** `npm test` — Expected: FAIL.
- [ ] **Step 3: Implement** (`SOON = ['Neon']`; the CLI column and its heading render only when `hasCli`).
- [ ] **Step 4: Run** `npm test`, `tsc -b`, `npm run lint` — Expected: pass.
- [ ] **Step 5: Commit** (as agreed).

### Task 9: Documents for Part 2, and a real check

**Files:** `README.md` (Cloudflare in "How a provider is checked"), `backend/README.md` (Cloudflare provider section: token, validation, layers), `frontend/README.md` (How to get a key), `backend/docs/generators/gen_package_structure.py` → `package-structure.svg`, the spec's "Builder" notes resolved in place.

- [ ] **Step 1:** Edit and regenerate; look at the `.svg`.
- [ ] **Step 2:** With Leony's real read-only token, connect the Pack's Cloudflare account locally and check the box shows the Workers row with its real status (no token printed anywhere).
- [ ] **Step 3: Commit** (as agreed).
