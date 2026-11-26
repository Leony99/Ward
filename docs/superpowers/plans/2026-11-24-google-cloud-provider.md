# Google Cloud provider Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Connect a Google Cloud project to a Ward project with a read-only service account key (validated, encrypted), discover its products through Cloud Asset Inventory and read Cloud Run and Cloud Scheduler statuses.

**Architecture:** The `Provider` contract gains credentials (`needsCredentials`, `validate`); a connection stores its key encrypted (`Encryptor`) with an `account` label. `GoogleCloudProvider` (package `provider.google`) gets a token with a hand-made JWT bearer exchange, checks permissions with `testIamPermissions`, discovers with `searchAllResources` and reads Cloud Run v2 / Cloud Scheduler v1. The modal shows a guide when the provider needs credentials.

**Tech Stack:** Java 21, Spring Boot 4.1 (`RestClient`), JDK `java.security` (RS256), OkHttp `MockWebServer` in tests; React 19, TanStack Query, Vitest.

**Spec:** `docs/superpowers/specs/2026-11-24-google-cloud-provider-design.md` (and the base: `2026-11-24-provider-map-design.md`)

## Global Constraints

- One commit for the whole work (Leony), on `feature/provider-map`; no push.
- The key is never logged, never returned by the API, stored only encrypted; only `account` (`"<project_id> · <client_email>"`) goes back.
- `token_uri` must equal `https://oauth2.googleapis.com/token` (configurable only through `ward.google.token-uri`, for tests).
- Scope `https://www.googleapis.com/auth/cloud-platform.read-only`.
- Required and forbidden permissions exactly as the spec lists them.
- Texts in en and pt-BR; the screen's `detail.*`/`key.*` keys mirror the backend's.
- Docs (READMEs, diagrams) updated in the same work.

## Review Focus

1. A key whose `token_uri` points elsewhere: refused before any network call.
2. A key with `roles/owner`: refused with the forbidden permissions listed.
3. Editing a project without sending credentials keeps the stored key (not erased).
4. A Google 403 while reading: the box is "no access", not a crash of the tick.
5. More than one page of assets (`nextPageToken`): every page is read.

---

### Task 1: Credentials in the contract, the model and the API

**Files:** `provider/{Provider,ProviderConnection,Validation,ProviderController}.java`; `project/{ProjectProvider,ProjectService}.java`, `project/dto/{ProjectRequest,ProviderRequest,ProviderResponse}.java`; `db/migration/V6__provider_credentials.sql`; `check/{MonitoredConnection,MonitoredProjectCache,CheckService}.java`; messages; tests `ProviderRegistryTest`, `ProjectTest`, `CheckServiceTest`, `ChannelTest`; `support/{FakeProvider,TestcontainersConfig}.java`.

**Interfaces (produced):**
- `record Validation(String account, List<Detail> problems)` with `static Validation ok(String account)`, `boolean valid()`.
- `Provider`: `default boolean needsCredentials() { return false; }`, `default Validation validate(String credentials) { return Validation.ok(null); }`.
- `ProviderConnection(UUID connectionId, UUID projectId, String provider, String credentials)` (credentials decrypted, null when none).
- `ProviderRequest(@NotBlank String provider, String credentials)`; `ProjectRequest.providers: List<@Valid ProviderRequest>`.
- `ProviderResponse(..., String account, ...)` (after `name`).
- `GET /api/providers` → `[{key, name, needsCredentials}]`; `POST /api/providers/{key}/validate {credentials}` → `{account, problems:[{code,args}]}` (404 unknown key).
- V6: `project_provider.credentials BYTEA`, `project_provider.account VARCHAR(200)`.
- Messages: `error.provider.key-needed` ("{0} needs a key." / "{0} precisa de uma chave."), `error.provider.key-problem` ("The key for {0} was not accepted: {1}" / "A chave de {0} não foi aceita: {1}").
- Test support: a third fake `FakeKeyProvider` key `fake-key`, name `Keyed Cloud`, `needsCredentials` true; `validate("good")` → `ok("acct")`, anything else → problem `key.invalid`.

- [ ] Tests first: `ProviderRegistryTest` (`needsCredentials` listed; validate endpoint ok/problems/404); `ProjectTest` (connect `fake-key` without credentials → 400 "Keyed Cloud needs a key."; with `bad` → 400 key problem; with `good` → 201, `account` = `acct`, column `credentials` not null and not containing `good`; edit with `credentials: null` keeps it; the fake provider receives the decrypted credentials in `ProviderConnection`). Adjust existing tests to the `[{provider}]` shape.
- [ ] Run → FAIL; implement; `./mvnw -q clean verify` → green.

### Task 2: GoogleCloudProvider

**Files:** `provider/google/{GoogleCloudProvider,GoogleKey,GoogleToken,GoogleApi,GoogleProducts}.java`; `application.properties` (`ward.google.*` base URLs, token uri); messages (`key.*`, `detail.run-*`, `detail.job-*`); tests `provider/google/GoogleCloudProviderTest.java` (MockWebServer serving token, resource manager, asset, run, scheduler).

**Interfaces (produced):**
- `GoogleKey.parse(String json, String allowedTokenUri)` → `GoogleKey(projectId, clientEmail, privateKey PrivateKey, tokenUri)` or throws `KeyProblem(Detail)`.
- `GoogleToken.fetch(GoogleKey, RestClient)` → `(String accessToken, Instant expiresAt)`; RS256 JWT `{iss, scope, aud, iat, exp=iat+3600}`, form `grant_type=urn:ietf:params:oauth:grant-type:jwt-bearer`.
- `GoogleCloudProvider implements Provider` key `google-cloud`, name `Google Cloud`, `needsCredentials` true; `validate` per spec (shape → token → permissions → asset API on); `inspect` per spec (pages, products order, Cloud Run/Scheduler statuses; failure → throws).
- Detail/problem keys: `key.invalid`, `key.token-uri`, `key.refused` {0}, `key.missing` {0 permission} {1 role}, `key.too-much` {0 list}, `key.asset-api-off` {0 project}; `detail.run-revision` {0}, `detail.run-not-ready` {0 service} {1 message}, `detail.job-failed` {0 job} {1 code}, `detail.job-paused` {0 job}.
- Properties: `ward.google.token-uri=https://oauth2.googleapis.com/token`, `ward.google.resource-manager-url`, `ward.google.asset-url`, `ward.google.run-url`, `ward.google.scheduler-url` (defaults to the real hosts).

- [ ] Tests first (real RSA key generated in the test; MockWebServer dispatcher by path): validate → each problem and the ok case (the JWT posted to the token endpoint is signed and has the scope); inspect → products grouped/ordered with resource names, Cloud Run ready/not ready, Scheduler failed/paused, two asset pages, a 403 throws; token reused within its life.
- [ ] Run → FAIL; implement; `./mvnw -q clean verify` → green.

### Task 3: The guide in the modal

**Files:** `api/{types,queries}.ts` (`ProviderInfo.needsCredentials`, `Provider.account`, `ProviderRequest`, `useValidateKey`); `components/{ProjectModal,ProviderKeyGuide}.tsx` (+ tests); `pages/Dashboard.tsx`; i18n (`guide.*`, `key.*`, `detail.run-*`, `detail.job-*`).

- [ ] Tests first: choosing a provider that needs a key opens the guide (5 steps, the gcloud commands, the organization note) instead of adding a row; "Check key" with a file or pasted text calls validate; problems show translated; a valid key shows the account and "Connect" adds the row (with the account); saving sends `[{provider, credentials}]` with the key only for new/replaced ones; a connected row offers "Replace key"; providers without key keep the plain add.
- [ ] Run → FAIL; implement; `npx tsc -b && npm run lint && npm test` → green; check the guide in the browser (temporary playwright-core).

### Task 4: Docs, review, commit

- [ ] Backend README (provider, key, validation, routes), `google-cloud/README.md` (how Pack's own project would connect), frontend README; diagrams: routes, ERD (V6), package and folder structure, flows if changed. Root README link to this spec/plan.
- [ ] Self-review of the whole work against the spec and the Review Focus; fixes with tests.
- [ ] One commit: `git commit -m "Google Cloud: primeiro provedor, com chave só de leitura"`.
