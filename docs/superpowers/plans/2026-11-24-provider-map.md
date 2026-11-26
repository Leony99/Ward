# Provider map (base) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace hand-made components with connected providers and the products Ward discovers through them, end to end (database, check engine, reports, API, dashboard card, project modal), tested with a fake provider.

**Architecture:** A `Provider` interface (package `provider`) with one Spring bean per provider; `ProviderRegistry` lists them. A project has ordered `ProjectProvider` connections, each with stored `ProviderProduct`s. The tick asks each connection's provider to `inspect` (discover + status), syncs the stored products, decides changes per product with `StatusRule`, records changes in `status_event`, and reports per product. Product status lives in memory (`CurrentState`), as component status did.

**Tech Stack:** Java 21, Spring Boot 4.1, JPA, Flyway, PostgreSQL 18, JUnit 6 + Testcontainers; React 19, TanStack Query, Tailwind 4, Vitest.

**Spec:** `docs/superpowers/specs/2026-11-24-provider-map-design.md`

## Global Constraints

- Code, comments, docs, API and database in English; screen texts and reports in en and pt-BR (`messages*.properties`, `frontend/src/i18n/*.json`).
- Names only: box = provider name ("Google Cloud"); row = product name ("Google Cloud Run"); never a resource name as a title. Several resources = the number next to the name, plain cyan text.
- No arrows. No hand-made boxes. No real provider, no credentials.
- `SLEEPING` and `PRESENT` are never reported and count as fine; only "down" ↔ "not down" is a change.
- A row in `status_event` only on a change or a product's first status (Neon must keep sleeping).
- Every task updates the README sections and the SVG diagrams it makes untrue (generators in `*/docs/generators/`), in the same commit.
- One commit per task on `feature/provider-map`; never push or merge without Leony asking.

## Review Focus

1. A provider answers the same product key twice in one inspection: the first wins, no unique-key crash (test in Task 3).
2. A provider is removed from the project while a tick runs: its products' results are discarded, nothing is reported for them (Task 3).
3. A connection whose provider no longer exists in the code (bean gone): the dashboard still shows the box with the key as name and the tick skips it without failing the project (Tasks 2 and 3).
4. A connection inspected with zero products: the box says "no products found", not "checking…" forever (Tasks 3 and 5).
5. An inspection slower than the ceiling counts as a failed attempt of that provider only; the others are reported normally (Tasks 3 and 4).

---

### Task 1: The provider contract and the list of available providers

**Files:**
- Create: `backend/src/main/java/com/leonycosta/ward/provider/{Provider,ProviderConnection,Inspection,ProductReport,ProductStatus,Detail,ProviderRegistry,ProviderController}.java`
- Create: `backend/src/test/java/com/leonycosta/ward/support/FakeProvider.java`, `backend/src/test/java/com/leonycosta/ward/provider/ProviderRegistryTest.java`
- Modify: `backend/src/test/java/com/leonycosta/ward/support/TestcontainersConfig.java` (register two fake beans), `backend/README.md`, `backend/docs/generators/gen_routes.py`, `gen_package_structure.py`

**Interfaces:**
- Produces:
  - `interface Provider { String key(); String name(); Inspection inspect(ProviderConnection connection); }` — `key` is lowercase kebab, stable, stored in the database (e.g. `google-cloud`).
  - `record ProviderConnection(UUID connectionId, UUID projectId, String provider)`
  - `record Inspection(List<ProductReport> products)`
  - `record ProductReport(String product, String name, List<String> resources, ProductStatus status, Detail detail)` — `detail` nullable.
  - `enum ProductStatus { UP, DOWN, SLEEPING, PRESENT }` with `boolean down()` (true only for `DOWN`).
  - `record Detail(String code, List<String> args)` — a message key in `messages*.properties` plus its arguments.
  - `@Component ProviderRegistry(List<Provider>)`: `List<Provider> available()` (sorted by name), `Optional<Provider> find(String key)`.
  - `GET /api/providers` → `[{key, name}]` (login required).
  - Test support: `FakeProvider(String key, String name)` with `answer(UUID projectId, Supplier<Inspection>)` (default: empty inspection) and `reset()`; beans `fake` ("Fake Cloud") and `fake-two` ("Other Cloud").

- [ ] **Step 1: Failing tests** — `ProviderRegistryTest` (integration): `GET /api/providers` as a user → `[{key:"fake",name:"Fake Cloud"},{key:"fake-two",name:"Other Cloud"}]` sorted by name; without login → 401; `registry.find("nope")` empty.
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=ProviderRegistryTest` — Expected: compilation failure (classes missing).
- [ ] **Step 3: Implement** the records, the registry and the controller (`record ProviderInfo(String key, String name)` as the response).
- [ ] **Step 4: Run** the same — Expected: PASS. Then `./mvnw -q verify` — Expected: all green.
- [ ] **Step 5: Docs** — backend README routes table + `provider` package in the packages section; regenerate `routes.svg` and `package-structure.svg`.
- [ ] **Step 6: Commit** — the spec and the plan go in this first commit too: `git add docs/superpowers backend && git commit -m "Contrato dos provedores e a lista dos disponíveis"`

### Task 2: Providers connected to a project

**Files:**
- Create: `backend/src/main/resources/db/migration/V4__project_providers.sql`, `backend/src/main/java/com/leonycosta/ward/project/{ProjectProvider,ProviderProduct}.java`, `project/dto/{ProviderResponse,ProductResponse,DetailResponse}.java`
- Modify: `project/{Project,ProjectService}.java`, `project/dto/{ProjectRequest,ProjectResponse}.java`, messages, `ProjectTest.java`, docs (`gen_erd.py`, README)

**Interfaces:**
- Consumes: `ProviderRegistry.find`, `Detail`.
- Produces:
  - Tables `project_provider` and `provider_product` exactly as the spec's Model section (`provider` holds the provider **key**, VARCHAR(30)). Components stay until Task 3.
  - `Project.getProviders(): List<ProjectProvider>` (`@OneToMany(mappedBy = "project", cascade = ALL, orphanRemoval = true) @OrderBy("position")`); `ProjectProvider(id, project, provider, position, products)`; `ProviderProduct(id, projectProvider, product, name, resources, position, discoveredAt)` with `List<String> resourceList()` (the `resources` text split by `\n`, empty when blank).
  - `ProjectRequest.providers: List<String>` (keys in box order; null = empty in this task).
  - `ProjectResponse.providers: List<ProviderResponse>`; `ProviderResponse(UUID id, String provider, String name, boolean unreachable, DetailResponse error, Instant inspectedAt, List<ProductResponse> products)`; `ProductResponse(UUID id, String product, String name, List<String> resources, String status, DetailResponse detail, Instant checkedAt)`; `DetailResponse(String code, List<String> args)`. In this task: `unreachable=false`, `error=null`, `inspectedAt=null`, products from the database with `status="CHECKING"`.
  - Messages: `error.provider.unknown` ("Unknown provider: {0}." / "Provedor desconhecido: {0}."), `error.provider.duplicate` ("{0} is connected twice." / "{0} está conectado duas vezes.").
- [ ] **Step 1: Failing tests** in `ProjectTest`: create with `providers: ["fake","fake-two"]` → response providers in that order with names "Fake Cloud", "Other Cloud", empty products; edit to `["fake-two"]` keeps the same id for `fake-two` and removes `fake` (and its products, inserted directly with `JdbcTemplate`); unknown key → 400 with the message; duplicate → 400; a stored connection whose key has no bean (insert `ghost` via JDBC) → dashboard lists it with `name = "ghost"`.
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=ProjectTest` — Expected: FAIL (no `providers` field).
- [ ] **Step 3: Implement** V4 (tables + unique keys + indexes `(project_id, position)` and `(project_provider_id, position)`), entities, mapping in `ProjectService.apply` (keep rows of kept keys, `position` = index), validation, response.
- [ ] **Step 4: Run** `./mvnw -q verify` — Expected: all green.
- [ ] **Step 5: Docs** — ERD (two new tables), backend README (project JSON and rules).
- [ ] **Step 6: Commit** — `git commit -m "Provedores conectados ao projeto"`

### Task 3: The check engine on products; components removed (backend)

**Files:**
- Create: `V5__products_replace_components.sql`, `check/{ProductState,ProductSync,MonitoredConnection}.java`
- Modify: `check/{CheckService,StatusRule,Outcome,CurrentState,StatusLookup,DueProjects,MonitoredProject,MonitoredComponentCache,StatusEvent,StatusEventRepository,CheckConfig}.java`, `alert/{ReportLine,Report,AlertText}.java`, `project/{Project,ProjectService,ProjectChanged}.java`, dtos, messages, `application*.properties`
- Delete: `project/{Component,ComponentRepository}.java`, `project/dto/{ComponentRequest,ComponentResponse}.java`, `check/{MonitoredComponent,ComponentState,ComponentStatus}.java`, `error.component.*` and component validation messages
- Tests: rewrite `CheckServiceTest`, `CheckServiceTimingTest`, `StatusRuleTest`, `CurrentStateTest`, `DueProjectsTest`, `AlertTextTest` around products; replace component usages in `ProjectTest`, `ChannelTest`, `MeLocaleTest`, `SecurityTest` and the other tests that create projects
- Docs: backend README (the run, the rule, reports), `gen_flow.py` (the code flow now follows a product), ERD, package and folder diagrams

**Interfaces:**
- Consumes: Task 1 contract, Task 2 entities/DTOs.
- Produces:
  - V5: drop `status_event`, drop `component`; create `status_event(id UUID PK, product_id UUID NOT NULL REFERENCES provider_product ON DELETE CASCADE, status VARCHAR(20) NOT NULL, occurred_at TIMESTAMPTZ NOT NULL, detail_code VARCHAR(80), detail_args VARCHAR(300))`, index `(product_id, occurred_at DESC)`.
  - `ProjectRequest.providers` required (`@NotNull`); `components` gone from request and response.
  - `record MonitoredConnection(UUID connectionId, String provider, String providerName)`; `MonitoredProject(..., List<MonitoredConnection> connections)` — only projects with ≥ 1 connection.
  - `record ProductState(ProductStatus status, Detail detail, Instant checkedAt, Instant downSince, Boolean lastRecordedDown)` with `static ProductState initial(Boolean lastRecordedDown, Instant downSince)`.
  - `StatusRule.decide(ProductState current, ProductReport first, ProductReport retry, Instant at): Outcome` — the retry's status wins when present; change only when "down" flips (`WENT_DOWN` also on a first record that is down; a first record not down records but is no change); `SLEEPING`/`PRESENT` are "not down".
  - `ProductSync.sync(UUID connectionId, Inspection inspection): Synced` with `record Synced(Map<String, UUID> productIds, Set<UUID> removed)` — inserts new, deletes missing, updates name/resources/position when different (no write otherwise); duplicate keys: first wins.
  - `CurrentState` keyed by product id (same API names with `ProductState`), plus `markInspected(UUID connectionId, Instant)` / `inspectedAt(UUID connectionId)`.
  - `ProjectChanged(UUID projectId, Set<UUID> removedProducts)` — forgets those products.
  - `ReportLine(String product, String provider, ProductStatus status, Detail detail, Instant downSince, Change change, Duration downFor)`.
  - Properties: `ward.check.per-provider-timeout` (default 20s) replaces `per-component-timeout`.
  - `ProductResponse.status`: the product's `ProductStatus` name, or `CHECKING` before its first status; `ProviderResponse.inspectedAt` from memory; `nextCheckAt` null without connections.
- [ ] **Step 1: Failing tests** — carry every `CheckServiceTest` scenario over to a `fake` connection whose answers the test sets (retry once on DOWN; down/up report once; still down sends nothing; restart during an outage does not repeat; overlapping tick ignored; check now; ALWAYS vs CHANGES; report language; a failing notifier does not stop others; one provider throwing does not stop the other connection; a slow provider does not delay the other). New: products appear (rows created) and disappear (rows and history deleted, not reported); `SLEEPING` → `DOWN` reports, `DOWN` → `SLEEPING` reports "came back"; `PRESENT` never reports; duplicate product key in one inspection → one row; a connection removed during a tick → nothing reported for it; a `ghost` connection (no bean) is skipped; zero products → `inspectedAt` set and `products` empty. `AlertTextTest`: lines `✕ Google Cloud Run · Google Cloud · <detail> · down since …`, `◇ Neon Postgres · Neon · sleeping`, `○ Secret Manager · Google Cloud · exists`, in en and pt-BR.
- [ ] **Step 2: Run** `./mvnw -q test` — Expected: compilation failures/fails.
- [ ] **Step 3: Implement** in this order: V5 and the deletions; `ProductState`, `StatusRule`, `CurrentState`; `ProductSync`; cache and `DueProjects` (WARMUP = the project has not run since Ward started); `CheckService.runProject` (connections in parallel, per-provider ceiling, one retry for connections that threw or reported a `DOWN` product; an attempt that throws twice keeps its products' last status — reporting it is Task 4); `ReportLine`/`AlertText`; `StatusLookup` and the response.
- [ ] **Step 4: Run** `./mvnw -q verify` — Expected: all green.
- [ ] **Step 5: Docs** — README, flow, ERD, package and folder diagrams (checked as images).
- [ ] **Step 6: Commit** — `git commit -m "Checagem por produto e fim das partes"`

### Task 4: Unreachable provider

**Files:** Modify `check/{CheckService,CurrentState,StatusLookup}.java`, `alert/{Report,AlertText}.java`, messages, `CheckServiceTest`, `AlertTextTest`, README.

**Interfaces:**
- Produces: `CurrentState.unreachable(UUID connectionId): Optional<Detail>` / `markUnreachable(UUID, Detail)` / `clearUnreachable(UUID)`; `Report.unreachable: List<UnreachableLine>` with `record UnreachableLine(String provider, Detail error, Change change)` (`WENT_DOWN` when it starts, `CAME_BACK` when it ends); `ProviderResponse.unreachable/error` filled; messages `detail.provider-error` ("could not read the provider: {0}" / "não foi possível ler o provedor: {0}") and `detail.timed-out`.
- [ ] **Step 1: Failing tests** — a connection that throws on both attempts: dashboard `unreachable=true` with the error, products keep their last status; report once ("could not read Fake Cloud"), not again on the next run; when it answers again, one "came back" report and `unreachable=false`; a slow inspection past the ceiling counts as a failed attempt with `detail.timed-out`.
- [ ] **Step 2–4:** run (FAIL) → implement → `./mvnw -q verify` (green).
- [ ] **Step 5: Docs** — README statuses table.
- [ ] **Step 6: Commit** — `git commit -m "Provedor sem acesso no card e no relatório"`

### Task 5: The card: provider boxes and product rows (frontend)

**Files:**
- Create: `frontend/src/components/{ProviderBox,ProductRow}.tsx` (+ tests)
- Modify: `api/types.ts`, `components/{ProjectCard,StatusMark,Totals,status}.ts(x)`, `pages/Dashboard.tsx` (legend), `test/data.ts`, i18n, every test that builds components
- Delete: `components/{ComponentNode,Arrow}.tsx`
- Docs: frontend README (card, legend), `gen_folder_structure.py`, `gen_flow.py` if it shows the card

**Interfaces:**
- Consumes: the API of Tasks 2–4.
- Produces: types `Provider { id, provider, name, unreachable, error: Detail | null, inspectedAt, products: Product[] }`, `Product { id, product, name, resources: string[], status: ProductStatus, detail: Detail | null, checkedAt }`, `ProductStatus = 'UP' | 'DOWN' | 'SLEEPING' | 'PRESENT' | 'CHECKING'`, `Detail { code, args }`; `detailText(detail, t)` in `status.ts` (translates `detail.*` keys from the screen JSON, which gets the same keys as the backend); test helpers `provider(name, products)`, `product(name, status, extra)`.
- [ ] **Step 1: Failing tests** — card: boxes in order with provider name and product count; rows with mark per status (`data-status`), product name, cyan count only when `resources.length > 1`; clicking a row with resources shows their names, clicking again hides; box before its first run shows "checking…"; inspected with no products shows "no products found"; unreachable box is marked and shows the translated error; badge/totals count products (`SLEEPING`/`PRESENT` count as fine); footer "2 providers · 5 products"; legend has up, down, sleeping, exists, checking; pt-BR versions.
- [ ] **Step 2: Run** `npm test` — Expected: FAIL.
- [ ] **Step 3: Implement** following the approved sketch `map-stacked-v3.html` (stacked boxes, rows with mark + name + cyan count + muted detail on the right).
- [ ] **Step 4: Run** `npx tsc -b && npm run lint && npm test` — Expected: clean and green. Look at the card in the browser with mocked API (temporary playwright-core in the scratchpad, removed after).
- [ ] **Step 5: Docs** — frontend README and diagrams.
- [ ] **Step 6: Commit** — `git commit -m "Card com caixas de provedor e linhas de produto"`

### Task 6: The project modal: providers instead of components

**Files:** Modify `components/ProjectModal.tsx` (+ test), `api/{queries,types}.ts`, `pages/Dashboard.tsx`, i18n, frontend README, `gen_routes.py` (frontend), `gen_flow.py` (create a project).

**Interfaces:**
- Consumes: `GET /api/providers`, `ProjectRequest.providers`.
- Produces: `useProviders()` (`GET /api/providers`, `staleTime: Infinity`); `ProjectRequest { name, description, providers: string[], schedule }`.
- [ ] **Step 1: Failing tests** — "Providers" panel lists the connected ones in order with ↑ ↓ ×; "+ Provider" offers only available, not-yet-connected ones; saving sends `providers` keys in order; an empty list from `GET /api/providers` shows "Providers arrive soon — Google Cloud is the first." (pt-BR: "Os provedores chegam em breve — o Google Cloud é o primeiro."); a connected key missing from the available list still shows (by key) and can be removed; the dashboard test creates via POST with `providers`.
- [ ] **Step 2–4:** run (FAIL) → implement → `npx tsc -b && npm run lint && npm test` (green); check the modal in the browser.
- [ ] **Step 5: Docs** — README (create/edit), routes and flow diagrams.
- [ ] **Step 6: Commit** — `git commit -m "Modal do projeto com provedores no lugar das partes"`

After Task 6: whole-branch review (self-review, no subagent), then stop. The branch is not merged until Google Cloud is done.
