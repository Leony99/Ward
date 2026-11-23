# Check schedules and reports per project — implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** each project chooses when it is checked (an interval or fixed times of day) and gets a report at the end of each check (always, or only when a component goes down or comes back), triggered in production by a Cloud Scheduler tick every 5 minutes.

**Architecture:** the schedule lives on the `project` row and, at run time, in memory (`MonitoredComponentCache` now returns `MonitoredProject`s). Each `POST /internal/check` is a *tick*: `DueProjects` picks the projects with a slot in `(previous tick, now]` (or just saved, or never checked since start), `CheckService` checks them in parallel with one immediate retry per failure, `StatusRule` decides the status and the change, and `AlertService` sends one report per project through the existing notifiers. No database access on a tick except status changes, cache reloads and the first load of a component's last event.

**Tech Stack:** Java 21, Spring Boot 4.1, JPA + Flyway (PostgreSQL 18), JUnit/Mockito/Testcontainers; React 19 + TypeScript, TanStack Query, react-i18next, Vitest.

**Spec:** [docs/superpowers/specs/2026-11-21-check-schedules-design.md](../specs/2026-11-21-check-schedules-design.md)

## Global Constraints

- Intervals: exactly 15, 30, 60, 120, 360, 720 minutes. Daily: 1 to 6 distinct `HH:MM` times, minutes multiple of 5.
- Defaults (new projects and migrated rows): `INTERVAL`, 60 min, `CHANGES`, `America/Sao_Paulo`.
- Retry: one more attempt `ward.check.retry-delay` (default `5s`) after a failure; 2 failures = DOWN.
- Report modes: `ALWAYS` (every run) and `CHANGES` (only a run where a component went UP→DOWN, DOWN→UP, or was first recorded as DOWN). Never repeat a "down" while it stays down.
- A tick never reads the database by itself (Neon must sleep). Allowed: cache reloads (ProjectChanged, every 6 h), the first load of a component's last `status_event`, writing status changes.
- Single Cloud Run instance; Cloud Run timeout 60 s; Scheduler job `*/5 * * * *`, attempt deadline 60 s, no retry.
- Every user-facing text in `messages.properties` + `messages_pt_BR.properties` and `en.json` + `pt-BR.json`. Code, database and docs in English.
- Leony's git rules: no commit per task. Everything stays uncommitted until the end; the branch and the commit split are asked before committing. Never push without being asked.
- READMEs and SVG diagrams updated in the same work (Task 7).
- Backend tests: `cd backend && ./mvnw -q test` (Docker Desktop open). Frontend: `cd frontend && npm run typecheck && npm test`.

## Review Focus

1. **Restart in the middle of an outage** (deploy while the API is down): in `CHANGES`, the first run after the restart must not send "went down" again → test in Task 5 (`restartDuringOutageDoesNotRepeatTheDownReport`).
2. **A tick slower than 5 minutes / two ticks at once**: the second is ignored, no double report → test in Task 5 (`overlappingTickIsIgnored`).
3. **Midnight and time zones**: a daily `00:00` slot, a window that crosses midnight, a project in another zone than the server → tests in Task 1.
4. **Schedule edited between ticks**: the next tick uses the new schedule (cache reloaded on ProjectChanged) → test in Task 5 (`changedScheduleIsUsedOnTheNextTick`).
5. **One channel or one project failing**: a Discord error in project A does not stop project B's run, state or report → test in Task 5 (`aFailingReportDoesNotStopOtherProjects`).

---

### Task 1: Schedule model and migration

**Files:**
- Create: `backend/src/main/resources/db/migration/V2__check_schedules.sql`
- Create: `backend/src/main/java/com/leonycosta/ward/project/ScheduleType.java`, `ReportMode.java`, `Schedule.java`
- Modify: `backend/src/main/java/com/leonycosta/ward/project/Project.java`
- Test: `backend/src/test/java/com/leonycosta/ward/project/ScheduleTest.java`

**Interfaces:**
- Produces:
  - `enum ScheduleType { INTERVAL, DAILY }`, `enum ReportMode { CHANGES, ALWAYS }`
  - `record Schedule(ScheduleType type, Integer intervalMinutes, List<LocalTime> dailyTimes, ZoneId zone)`
    - `static Schedule defaults()` → INTERVAL, 60, empty list, `America/Sao_Paulo`
    - `static final List<Integer> INTERVALS = List.of(15, 30, 60, 120, 360, 720)`, `static final int MAX_DAILY_TIMES = 6`
    - `Optional<Instant> slotIn(Instant afterExclusive, Instant upToInclusive)` → the latest slot in the window, if any
    - `Instant nextAfter(Instant at)` → the first slot strictly after `at`
  - `Project`: columns `schedule_type`, `interval_minutes`, `daily_times` (text `"06:00,18:00"`), `time_zone`, `report_mode`; `Schedule getSchedule()`, `void setSchedule(Schedule)`, `ReportMode getReportMode()`, `setReportMode(ReportMode)`.

- [ ] **Step 1: Write `ScheduleTest`** (pure JUnit, no Spring). Cases, all with `ZoneId.of("America/Sao_Paulo")` unless stated:
  - `hourlySlotInsideTheWindow`: interval 60, window `(05:57, 06:02]` local → slot `06:00` local.
  - `noSlotOutsideTheWindow`: interval 60, `(06:02, 06:07]` → empty.
  - `quarterHourSlots`: interval 15, `(06:12, 06:17]` → `06:15`.
  - `twelveHourSlotsAreMidnightAndNoon`: interval 720, `nextAfter(10:00)` → `12:00`; `nextAfter(12:00)` → next day `00:00`.
  - `dailyTimes`: DAILY `[06:00, 18:00]`, `(05:55, 06:00]` → `06:00`; `nextAfter(06:00)` → `18:00`; `nextAfter(18:30)` → next day `06:00`.
  - `dailyMidnightAcrossTheWindow`: DAILY `[00:00]`, window `(23:58 day 1, 00:03 day 2]` → `00:00` day 2.
  - `slotIsInTheProjectZone`: DAILY `[06:00]`, zone `Asia/Tokyo`, window around `21:00Z` of the previous day → slot found; same window with São Paulo → empty.
  - `windowEndIsInclusiveStartExclusive`: interval 60, `(06:00, 06:05]` → empty; `(05:55, 06:00]` → `06:00`.
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=ScheduleTest` → FAIL (classes missing).
- [ ] **Step 3: Implement** `Schedule` (slots computed per local date in `zone`: interval slots = multiples of `intervalMinutes` from local midnight; daily = the listed times; a non-existent local time is skipped, a repeated one counts once — use `ZonedDateTime.ofStrict` / `ZoneRules.isValidOffset`), the enums, and the `Project` fields (`@Enumerated(STRING)`; `dailyTimes` kept as `String` column, converted in `getSchedule`/`setSchedule`).
- [ ] **Step 4: Write `V2__check_schedules.sql`**: add the five columns `NOT NULL` with defaults `'INTERVAL'`, `60` (nullable for DAILY → `interval_minutes INT NULL DEFAULT 60`), `daily_times VARCHAR(40) NULL`, `time_zone VARCHAR(60) NOT NULL DEFAULT 'America/Sao_Paulo'`, `report_mode VARCHAR(20) NOT NULL DEFAULT 'CHANGES'`, plus `CHECK (schedule_type IN ('INTERVAL','DAILY'))` and `CHECK (report_mode IN ('CHANGES','ALWAYS'))`.
- [ ] **Step 5: Run** `./mvnw -q test -Dtest=ScheduleTest,ProjectTest` → PASS (ProjectTest proves Hibernate validates against V2).

### Task 2: Project API — schedule, report mode, per-project times

**Files:**
- Create: `project/dto/ScheduleRequest.java`, `project/dto/ScheduleResponse.java`, `project/dto/ReportModeRequest.java`
- Modify: `project/dto/ProjectRequest.java`, `ProjectResponse.java`, `DashboardResponse.java`, `project/ProjectService.java`, `project/ProjectController.java`, `check/CurrentState.java`, `check/StatusLookup.java`, `messages.properties`, `messages_pt_BR.properties`
- Test: `backend/src/test/java/com/leonycosta/ward/project/ProjectTest.java` (extend)

**Interfaces:**
- Consumes: `Schedule`, `ScheduleType`, `ReportMode` (Task 1).
- Produces:
  - `record ScheduleRequest(@NotNull ScheduleType type, Integer intervalMinutes, List<String> dailyTimes, @NotBlank String timeZone)`
  - `record ScheduleResponse(ScheduleType type, Integer intervalMinutes, List<String> dailyTimes, String timeZone)`
  - `ProjectRequest(name, description, components, @NotNull @Valid ScheduleRequest schedule)`
  - `ProjectResponse(id, name, description, components, ScheduleResponse schedule, ReportMode reportMode, Instant lastCheckAt, Instant nextCheckAt)`
  - `DashboardResponse(List<ProjectResponse> projects)` (global `lastCheckAt` removed)
  - `PUT /api/projects/{id}/report-mode` with `ReportModeRequest(@NotNull ReportMode reportMode)` → `ProjectResponse`
  - `CurrentState.markRun(UUID projectId, Instant at)`, `Optional<Instant> lastRun(UUID projectId)`, `forgetProject(UUID projectId)`; `StatusLookup.lastRun(UUID projectId)`
  - Error codes: `error.schedule.interval`, `error.schedule.times`, `error.schedule.time-zone` (400 via `RuleViolationException`).

- [ ] **Step 1: Extend `ProjectTest`** (MockMvc integration, as the existing tests):
  - `createSavesTheSchedule`: POST with `{type: DAILY, dailyTimes: ["18:00","06:00"], timeZone: "America/Sao_Paulo"}` → 201, response `schedule.dailyTimes == ["06:00","18:00"]` (sorted), `reportMode == "CHANGES"`, `nextCheckAt` not null, `lastCheckAt` null.
  - `intervalOutsideTheListIs400`: interval 45 → 400 with the `error.schedule.interval` text (pt-BR and en, through `Accept-Language`).
  - `dailyTimesRules`: 0 times, 7 times, `"06:07"`, `"25:00"`, duplicates → 400 `error.schedule.times`.
  - `unknownTimeZoneIs400`: `"Mars/Base"` → 400 `error.schedule.time-zone`.
  - `reportModeEndpoint`: PUT `{reportMode: "ALWAYS"}` → 200 with `reportMode == "ALWAYS"`; another user's project → 404; without CSRF → 403.
  - `dashboardHasNoGlobalLastCheck`: GET `/api/projects` → JSON without `lastCheckAt` at the root.
  - Existing tests: add `schedule` to every request body they send (a helper `defaultSchedule()` in the test).
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=ProjectTest` → FAIL.
- [ ] **Step 3: Implement** in `ProjectService`: `validate` checks the schedule (INTERVAL: `Schedule.INTERVALS` contains it, `dailyTimes` ignored; DAILY: 1..6 distinct, parse `HH:mm`, minute % 5 == 0, stored sorted; zone via `ZoneId.of`, `DateTimeException` → time-zone error); `apply` sets it; `setReportMode(ownerId, projectId, mode)` publishes `ProjectChanged` (the cache must see the new mode); `response` fills `schedule`, `reportMode`, `lastCheckAt = status.lastRun(id)`, `nextCheckAt = schedule.nextAfter(clock.instant())` (null when the project has no component with a url). Inject `Clock`.
- [ ] **Step 4: Add the three error keys** in both `messages*.properties` (en: "Choose one of the intervals: 15 min, 30 min, 1 h, 2 h, 6 h or 12 h.", "Choose 1 to 6 different times, in steps of 5 minutes.", "Unknown time zone."; pt-BR equivalents).
- [ ] **Step 5: Run** `./mvnw -q test -Dtest=ProjectTest` → PASS.

### Task 3: Status rule with retry (replaces `AlertRule`)

**Files:**
- Create: `check/StatusRule.java`, `check/Change.java`, `check/Outcome.java`
- Modify: `check/ComponentState.java`
- Delete: `check/AlertRule.java`, `check/Decision.java`, `test/.../check/AlertRuleTest.java`
- Test: `backend/src/test/java/com/leonycosta/ward/check/StatusRuleTest.java`

**Interfaces:**
- Produces:
  - `ComponentState(ComponentStatus status, Integer httpStatus, String error, Long latencyMs, Instant checkedAt, Instant downSince, ComponentStatus lastRecorded)`; `static ComponentState initial(ComponentStatus lastRecorded, Instant downSince)` (status CHECKING; `lastRecorded` null = no event yet).
  - `enum Change { NONE, WENT_DOWN, CAME_BACK }`
  - `record Outcome(ComponentState next, Optional<ComponentStatus> record, Change change, Duration downFor)`
  - `@Component StatusRule`: `Outcome decide(ComponentState current, CheckResult first, CheckResult retry)` — `retry` is null when `first.up()`.

- [ ] **Step 1: Write `StatusRuleTest`:**
  - `upAtFirstAttempt`: new status UP, `record == UP` when `lastRecorded == null`, `change == NONE`.
  - `blipIsUp`: first fails, retry up → UP (retry's http/latency), `change == NONE`, nothing recorded if `lastRecorded == UP`.
  - `twoFailuresAreDown`: lastRecorded UP → DOWN, `record == DOWN`, `change == WENT_DOWN`, `downSince == first.at()`, error/http from the retry.
  - `firstRecordDownCountsAsWentDown`: lastRecorded null, both fail → `WENT_DOWN`.
  - `stillDownIsNoChange`: lastRecorded DOWN, both fail → `change == NONE`, nothing recorded, `downSince` kept.
  - `cameBack`: lastRecorded DOWN with downSince 05:00, up at 07:00 → `CAME_BACK`, `record == UP`, `downFor == 2h`.
  - `restartWhileDown`: `initial(DOWN, 05:00)`, both fail → `NONE` (no repeat).
- [ ] **Step 2: Run** `./mvnw -q test -Dtest=StatusRuleTest` → FAIL.
- [ ] **Step 3: Implement** `StatusRule` (pure, no Spring dependencies besides `@Component`) and the new `ComponentState`. Fix the compile errors this causes in `CheckService` and `StatusLookup` minimally (Task 5 rewrites `CheckService`); `CheckServiceTest`/`CheckServiceTimingTest` may be disabled with `@Disabled("rewritten in Task 5")` until then.
- [ ] **Step 4: Run** `./mvnw -q test -Dtest=StatusRuleTest,CurrentStateTest` → PASS.

### Task 4: Reports

**Files:**
- Create: `alert/Notice.java`, `alert/Report.java`, `alert/ReportLine.java`, `alert/ReportPolicy.java`
- Modify: `alert/AlertText.java`, `alert/Notifier.java`, `alert/DiscordNotifier.java`, `alert/EmailNotifier.java`, `alert/AlertService.java`, `alert/ChannelService.java` (test message), `messages.properties`, `messages_pt_BR.properties`
- Delete: `alert/AlertMessage.java`, `alert/AlertType.java`
- Test: `alert/AlertTextTest.java`, `alert/ReportPolicyTest.java` (new), `DiscordNotifierTest.java`, `EmailNotifierTest.java`, `ChannelTest.java` (adapt)

**Interfaces:**
- Consumes: `Change` (Task 3), `ReportMode` (Task 1), `MonitoredProject` (defined in Task 5 — here use only its fields through the `Report` record).
- Produces:
  - `record Notice(String title, List<String> lines, Tone tone)`, `enum Tone { BAD, GOOD, INFO }` (nested in `Notice`)
  - `record ReportLine(String component, String url, ComponentStatus status, Integer httpStatus, Long latencyMs, String error, Instant downSince, Change change, Duration downFor)`
  - `record Report(String project, Instant slot, ZoneId zone, Locale locale, List<ReportLine> lines)`; `boolean changed()` = any line with `change != NONE`
  - `Notifier.send(String target, Notice notice)`
  - `AlertText`: `Notice report(Report report, String dashboardUrl)`, `Notice test(String project, Locale locale, String dashboardUrl)`
  - `ReportPolicy`: `static boolean shouldSend(ReportMode mode, RunReason reason, boolean changed)` — `RunReason` is defined here as `enum RunReason { SCHEDULED, SAVED, WARMUP }` in `alert` (used by Task 5).
  - `AlertService.sendReport(UUID projectId, UUID ownerId, Report report)` — locale resolved by the caller through `ChannelService.ownerLocale`.

- [ ] **Step 1: Write `ReportPolicyTest`:** ALWAYS+SCHEDULED → true even without change; ALWAYS+SAVED → true; ALWAYS+WARMUP without change → false; CHANGES+SCHEDULED without change → false; CHANGES with change → true for all three reasons.
- [ ] **Step 2: Rewrite `AlertTextTest`** (both languages):
  - title, one change: `Pack — API went down · check of 06:00` / `Pack — API caiu · checagem das 06:00`; came back: `Pack — API is back up · …` / `Pack — API voltou · …`; 2+ changes: `Pack — 2 changes · …` / `Pack — 2 mudanças · …`; no change, all up: `Pack — all up · …` / `Pack — tudo no ar · …`; no change, n down: `Pack — 1 down · …` / `Pack — 1 fora do ar · …`.
  - lines order: changed, then down, then up (box order inside each group); down line has `✕`, the reason (`HTTP 503` or the translated `check.error.*`) and "down since"/"fora desde" with the date in the report zone; up line `✓ name · 200 · 180 ms`; came-back line adds "was down for 2 h 0 min"/"ficou fora por 2 h 0 min"; last line the dashboard link.
  - tone: BAD if any DOWN, else GOOD; test → INFO.
- [ ] **Step 3: Run** `./mvnw -q test -Dtest=ReportPolicyTest,AlertTextTest` → FAIL.
- [ ] **Step 4: Implement**: `AlertText` keys `report.title.went-down`, `report.title.came-back`, `report.title.changes`, `report.title.all-up`, `report.title.down`, `report.title.suffix` ("· check of {0}"), `report.line.down`, `report.line.up`, `report.line.down-for`; keep `alert.line.dashboard`, `alert.title.test`, `alert.line.test`, `alert.time-pattern`, `check.error.*`; drop the unused `alert.title.down/recovered`, `alert.line.address/reason/when/down-for`. Slot time format `HH:mm` in the report zone. `DiscordNotifier` colors by `Tone` (BAD red, GOOD mint, INFO cyan); `EmailNotifier` subject `[Ward] ` + title. `AlertService.sendReport` keeps today's behavior: every active available channel, a failure only logged.
- [ ] **Step 5: Adapt** `DiscordNotifierTest`, `EmailNotifierTest`, `ChannelTest` to `Notice`; run `./mvnw -q test -Dtest='*Notifier*,ChannelTest,AlertTextTest,ReportPolicyTest'` → PASS.

### Task 5: The tick

**Files:**
- Create: `check/MonitoredProject.java`, `check/DueProjects.java`, `check/Run.java`
- Modify: `check/MonitoredComponentCache.java`, `check/CheckService.java`, `check/CheckController.java`, `check/ScheduledCheck.java`, `project/ProjectRepository.java` (schedules of monitored projects), `application.properties` (`ward.check.retry-delay=5s`)
- Test: `check/DueProjectsTest.java` (new), `check/CheckServiceTest.java`, `check/CheckServiceTimingTest.java`, `check/CheckControllerTest.java` (rewrite/adapt)

**Interfaces:**
- Consumes: `Schedule`/`ReportMode` (1), `CurrentState.markRun/lastRun` (2), `StatusRule`/`Outcome`/`ComponentState` (3), `Report`/`ReportLine`/`ReportPolicy`/`RunReason`/`AlertService.sendReport` (4).
- Produces:
  - `record MonitoredProject(UUID projectId, String name, UUID ownerId, Schedule schedule, ReportMode reportMode, List<MonitoredComponent> components)`
  - `MonitoredComponentCache.projects(): List<MonitoredProject>` (replaces `components()`); `Set<UUID> takeSaved()` returns and clears the ids of projects created or with new/changed urls since the last call (filled by the `ProjectChanged` listener).
  - `record Run(MonitoredProject project, RunReason reason)`
  - `DueProjects.pick(List<MonitoredProject> projects, Instant previousTick, Instant now, Set<UUID> saved, Predicate<UUID> hasState): List<Run>` — SCHEDULED if `schedule.slotIn(previousTick, now)` is present; else SAVED if in `saved`; else WARMUP if some component has no state; else not due. Slot instant for the report = the slot, or `now` for SAVED/WARMUP.
  - `CheckService.tick(): OptionalInt` — empty when a tick is already running; otherwise the number of projects run. First tick after start: `previousTick = now - 5 min`.
  - `POST /internal/check` → `{"ran": true, "projects": n}` or `{"ran": false}`.
  - `ProjectChanged` gets a 4th field `Set<UUID> newComponents`? — no: `saved` is the project id itself, for create and for every update (an edit counts as "just saved"; *call taken here*: simpler than tracking new components, and an extra report after an edit is expected by whoever just edited).

- [ ] **Step 1: Write `DueProjectsTest`** (pure): scheduled slot in window → SCHEDULED; saved project without slot → SAVED; component without state → WARMUP; all states and no slot → not due; scheduled wins over saved.
- [ ] **Step 2: Rewrite `CheckServiceTest`** (Mockito, fake `Checker`, fixed `Clock`):
  - `retriesOnceAfterAFailure`: checker fails then succeeds → checker called twice for that component, status UP, no report in CHANGES (it was a blip).
  - `wentDownSendsOneReportAndRecordsDown` (CHANGES).
  - `stillDownSendsNothing` (CHANGES, second scheduled tick).
  - `cameBackSendsReport`.
  - `alwaysSendsEveryScheduledRun`.
  - `restartDuringOutageDoesNotRepeatTheDownReport`: empty memory, last event DOWN → WARMUP/SCHEDULED run with both failures → no report.
  - `overlappingTickIsIgnored`: a checker blocking on a latch; second `tick()` returns empty; no duplicate report.
  - `changedScheduleIsUsedOnTheNextTick`: cache returns DAILY 06:00 after a `ProjectChanged`; a tick at 07:00 does not run it.
  - `aFailingReportDoesNotStopOtherProjects`: `AlertService` throws for project A → project B still recorded and reported, both states saved.
  - `projectsRunInParallel` (in `CheckServiceTimingTest`): two projects whose checks each take 1 s → tick takes < 1.8 s.
  - Keep the existing "removed during the cycle" (forgotten generation) and "database down while recording" tests, adapted.
- [ ] **Step 3: Run** `./mvnw -q test -Dtest='DueProjectsTest,CheckService*'` → FAIL.
- [ ] **Step 4: Implement** `CheckService.tick` (projects in a virtual-thread executor; inside a project, components in parallel; failed ones retried after `retryDelay` in parallel; `StatusRule.decide`; save state unless forgotten; record `Outcome.record`; `CurrentState.markRun(project, now)`; build `Report` with the owner's locale and `ReportPolicy.shouldSend`; report failures logged), the cache changes, `DueProjects`, the controller and `ScheduledCheck` (calls `tick()`, comment updated: development only again).
- [ ] **Step 5: Adapt `CheckControllerTest`** to the new JSON; run the whole backend: `./mvnw -q test` → PASS (no `@Disabled` left; delete stale `target/surefire-reports` before counting).

### Task 6: Screens

**Files:**
- Create: `frontend/src/components/ScheduleField.tsx`, `ScheduleField.test.tsx`
- Modify: `api/types.ts`, `api/queries.ts`, `components/ProjectModal.tsx`, `components/NotificationsModal.tsx`, `components/ProjectCard.tsx`, `components/status.ts`, `pages/Dashboard.tsx`, `i18n/en.json`, `i18n/pt-BR.json`, `test/data.ts`, and the affected `*.test.tsx`

**Interfaces:**
- Consumes: the API of Task 2.
- Produces (TypeScript):
  - `type ScheduleType = 'INTERVAL' | 'DAILY'`, `type ReportMode = 'CHANGES' | 'ALWAYS'`
  - `interface Schedule { type: ScheduleType; intervalMinutes: number | null; dailyTimes: string[]; timeZone: string }`
  - `Project` + `schedule`, `reportMode`, `lastCheckAt`, `nextCheckAt`; `ProjectRequest` + `schedule`; `Dashboard` = `{ projects: Project[] }`
  - `useSaveReportMode(projectId)` → `PUT /api/projects/{id}/report-mode`
  - `ScheduleField({ value: Schedule, onChange: (s: Schedule) => void })`
  - `status.ts`: `nextCheckText(iso: string | null, now: Date, t: TFunction, language: string): string` → `"07:00"` same day, otherwise `"Nov 22, 06:00"` / `"22 nov, 06:00"` (Intl).
  - Default schedule for a new project: `{ type: 'INTERVAL', intervalMinutes: 60, dailyTimes: [], timeZone: Intl.DateTimeFormat().resolvedOptions().timeZone }`; on edit, the time zone is refreshed from the browser on save.

- [ ] **Step 1: Write `ScheduleField.test.tsx`**: switching to "every day" shows one time input `06:00`; "+ time" adds up to 6 then hides; removing leaves at least 1; time inputs have `step=300`; the interval select lists the six options with translated labels.
- [ ] **Step 2: Extend tests**: `ProjectModal.test` sends `schedule` in the request; `NotificationsModal.test` saves the report mode only when it changed (calls the new hook) and shows the two options; `ProjectCard.test` shows "last check 4 min ago · next at 07:00"; `Dashboard.test` no longer shows the global "checked" line.
- [ ] **Step 3: Run** `npm test` → FAIL.
- [ ] **Step 4: Implement** the component (the radio/select/time-list sketch of the spec), the modal sections (`schedule.*` and `report.*` keys in both JSON files), the card footer and the removal of the global line.
- [ ] **Step 5: Run** `npm run typecheck && npm test && npm run build` → PASS.

### Task 7: Production and documentation

**Files:**
- Modify: `google-cloud/setup.sh`, `google-cloud/README.md`, `google-cloud/docs/generators/gen_production.py` (+ `production.svg`), `backend/src/main/resources/application.properties` (comment), `README.md`, `backend/README.md`, `frontend/README.md`, `TOOLS.md`, diagram generators under `backend/docs/generators` (`gen_flow.py`, `gen_routes.py`, `gen_erd.py`, `gen_package_structure.py`, `gen_folder_structure.py`) and `frontend/docs/generators` (`gen_flow.py` if the project modal snippet changed, `gen_folder_structure.py`), with the regenerated `.svg`s.

- [ ] **Step 1: `setup.sh`**: step `scheduler` back (after `deploy`): job `ward-check`, `--schedule="*/5 * * * *"`, `Etc/UTC`, `POST $url/internal/check`, header `X-Ward-Key` from `ward-internal-key`, `--attempt-deadline=60s --max-retry-attempts=0`, create-or-update; steps list `… deploy scheduler budget`; remove `WARD_CHECK_SCHEDULED=true` from `deploy` and its comment; `apis` gets `cloudscheduler.googleapis.com` back.
- [ ] **Step 2: Docs**: `google-cloud/README.md` "When the checks run" (tick every 5 min, schedules per project, reports), steps table, costs (~8,600 calls/month; Scheduler 3rd job of the account); the production diagram gets the Scheduler card and arrow back; backend README (check cycle → tick, rule, reports, new endpoint, schedule validation, `ward.check.retry-delay`); frontend README (schedule field, report choice, card footer); root README stack/production lines.
- [ ] **Step 3: Diagrams**: update the generators from the real code (backend flow = one tick: Scheduler → `CheckController` → `CheckService.tick` → `DueProjects` → `HttpChecker` (with retry) → `StatusRule` → `StatusEventRepository` → `AlertService.sendReport` → `DiscordNotifier`; routes with `PUT /api/projects/{id}/report-mode`; ERD with the new `project` columns; packages with the new classes), run every generator, open each changed SVG in the browser (with the progress window) and check that no text overlaps.
- [ ] **Step 4: Final check**: `cd backend && ./mvnw -q test`; `cd frontend && npm run typecheck && npm test && npm run build`; `bash -n google-cloud/setup.sh`; then ask Leony the branch and the commit split before any commit.
