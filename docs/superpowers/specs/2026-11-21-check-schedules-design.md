# Check schedules and reports per project — design

Date: 2026-11-21. Status: approved by Leony (2026-11-21).

## Intent

Today Ward checks every component of every project every minute, and alerts only when a status **changes** (down after 2 failures in a row, or recovered). Leony wants each project to choose **when** it is checked and to get a **report at the end of each check**:

- a project can be checked at a fixed interval (e.g. once an hour) or at fixed times of day (e.g. every day at 06:00);
- at the end of each check, the project's channels get a report of how it went;
- the project chooses whether the report goes out **always** or **only when a status changes** (a component went down, or came back).

Why: that is how he wants Ward to work.

At the same time, production gets the external "alarm clock" it needs: on free Cloud Run the CPU is frozen between requests, so Ward's own timer cannot be trusted. A Cloud Scheduler job calls Ward every 5 minutes, and each call runs the projects whose time has come.

## Goals

- Per project: a schedule and a report mode, chosen in the project's screens.
- A failed check is retried right away; 2 failures in a row = down.
- One report per project per check, in the owner's language (pt-BR or en), on the project's active channels (Discord, e-mail).
- Production: Cloud Scheduler every 5 minutes calling `POST /internal/check`; still free (Cloud Run request-based billing, Neon asleep most of the time).

## Non-goals

- A "check now" button on the dashboard.
- Schedules per component (the schedule is the project's).
- Repeating the "down" report while a component stays down. Leony: one notice is enough for the owner to see it.
- Catching up on times missed while Ward was down (see the approach chosen).
- Checks from several regions, history screens, charts.

## Anti-goals (would be a failure even if it works)

- Waking Neon on every tick: the database sleeps when idle and its free quota is counted in hours. A tick must not query the database.
- Turning on Cloud Run's "CPU always allocated" (≈ US$45/month).
- Reports that cry wolf: a single failure must never be reported as down.

## Constraints

- Cloud Run, at most 1 instance, request-based billing: Ward only works inside a request. The check cycle runs inside `POST /internal/check`.
- Cloud Scheduler: 3 free jobs per billing account (Pack already uses 2). Ward's tick is one job.
- The state (each component's status) stays in memory, as today; the database only gets status **changes** (history).
- Everything stays bilingual (screens in `en.json`/`pt-BR.json`, reports in `messages*.properties`). Code, database and docs in English.
- READMEs and SVG diagrams updated in the same work.

## Approaches

Leony chose **A**.

**A) Times fixed on the clock (chosen).** "Every 1 h" runs at 00:00, 01:00, 02:00…; "every 15 min" at :00, :15, :30, :45; "every day at 06:00" at 06:00, in the project's time zone. On each tick Ward runs the projects that have a time between the previous tick and now. Nothing is stored in the database; the schedules live in memory with the components. Trade-off: a time that falls while Ward is down (a deploy, an outage) is skipped, and the project runs at its next time.

**B) Counted from the last check.** "Every 1 h" = one hour after the last run, stored in the database. Catches up after an outage, but writes to the database on every run (Neon awake much more often) and the times drift (06:03, 07:05…).

Also considered and dropped, for the alarm clock: Ward keeping itself awake (Cloud Run freezes the CPU between requests, and one restart breaks the chain); a Cloudflare Worker or GitHub Actions cron (one more piece; GitHub's cron is late and costs minutes on a private repository); an e2-micro VM (free, but 1 GB and Leony would maintain the machine); Cloud Run with the CPU always on (≈ US$45/month).

## Decided by Leony

- Schedule per project: interval, or fixed times of day.
- Report modes: **always** (every check sends the full report) and **changes only** (sends once when a component goes down, without repeating while it stays down, and once when it comes back up).
- Retry: when a component fails, check it again right away; 2 failures in a row = down.
- Alarm clock: Cloud Scheduler every **5 minutes**, no "CPU always on".
- Approach A.

## The design

### Schedule

Stored on the project:

| Field | Values | Notes |
|---|---|---|
| `schedule_type` | `INTERVAL` or `DAILY` | |
| `interval_minutes` | 15, 30, 60, 120, 360, 720 | only for `INTERVAL`; all divide 24 h, so the slots are the same every day |
| `daily_times` | 1 to 6 times `HH:MM`, minutes multiple of 5 | only for `DAILY`; stored as text `"06:00,18:00"` (*builder's call*) |
| `time_zone` | IANA name, e.g. `America/Sao_Paulo` | taken from the browser when the project is saved |
| `report_mode` | `CHANGES` or `ALWAYS` | |

Defaults (new projects and the migration of the existing ones): every 60 min, `CHANGES`, `America/Sao_Paulo`. *My call:* that keeps the current projects behaving like today (a notice when something goes down or comes back), at a pace that fits the free quota.

**Slots:** for `INTERVAL`, the slots are the multiples of `interval_minutes` counted from local midnight in the project's time zone; for `DAILY`, the listed times, in that time zone. Daylight saving: a slot that does not exist that day is skipped; one that happens twice runs once (*my call*; Brazil has no daylight saving today).

**Due:** a project is due on a tick if one of its slots is in `(previous tick, now]`. The previous tick is kept in memory; on the first tick after Ward starts, the window is the last 5 minutes. Projects without any monitored component (no url) never run.

Minutes must be multiples of 5 because the tick comes every 5 minutes: a time like 06:07 would always run at 06:10. The screen only offers multiples of 5.

### Tick (`POST /internal/check`)

Same endpoint and key (`X-Ward-Key`) as today. On each call:

1. reads the monitored projects and components from `MonitoredComponentCache` (memory; the cache now also carries each project's schedule, report mode and time zone);
2. picks the due projects;
3. checks all their components at the same time (virtual threads, as today);
4. a component that failed is checked **once more right away** (after ~5 s, *my call*), still inside the same call;
5. applies the rule (below), keeps the new state in memory, records only status **changes** in `status_event` (history, as today);
6. sends one report per project, according to its mode;
7. answers `{"ran": true, "projects": n}`.

If a tick is still running when the next one arrives, the new one is ignored (as today). The due projects run **at the same time**, not one after the other (*my call*), so a tick takes at most ~45 s whatever the number of projects (20 s per check + 5 s + 20 s), inside Cloud Run's 60 s timeout and the Scheduler job's 60 s deadline.

**Right after saving** (*my call*): a project that was just created, or a component with a new url, gets a first check on the next tick (within 5 minutes), outside its schedule, so the card does not stay blank until the next slot (up to 12 h, or a day). Its report follows the change rule in both modes (Leony, 2026-11-21: right after saving, nothing goes out unless something changed, even in `ALWAYS`): a new component that is already down gets its notice there (otherwise, still down on the next run, it would never be "a change"). From then on, the schedule rules.

In development (`local` profile), `ScheduledCheck` calls the same tick every minute (`ward.check.scheduled=true`); in production that flag goes back to off and Cloud Scheduler calls it.

### The rule (replaces `AlertRule`)

Per component, per run:

- first attempt up → **UP**;
- first attempt fails, second up → **UP** (it was a blip; nothing is reported);
- both fail → **DOWN**; `downSince` = first time it was seen down in a row of runs (kept in memory, and read from the last `status_event` on start, as today).

`status_event` gets a row when the status changes (UP→DOWN, DOWN→UP, or the first record of a component). The 2-failures-across-cycles counter goes away.

A run **changed** the project when at least one component went UP→DOWN or DOWN→UP. The first record of a component (it never had a status) only counts as a change if it is DOWN: a new component that is up is not news. Because the status after a restart comes from the last `status_event`, a restart does not repeat a notice that already went out.

### Report

One message per project per run, on every active channel of the project, in the owner's language:

```
Pack — API is down · check of 06:00     (pt-BR: Pack — API fora do ar · checagem das 06:00)
✕ API · https://pack-api…/actuator/health/liveness · HTTP 503 · down since Nov 21, 05:00
✓ Site · 200 · 180 ms
Dashboard: https://ward-….run.app
```

```
Pack — API is up · check of 07:00       (pt-BR: Pack — API no ar · checagem das 07:00)
✓ API · 200 · 95 ms · was down for 2 h 0 min
✓ Site · 200 · 180 ms
```

The title only states the status, never "went down" / "came back" (Leony, 2026-11-21). With one changed component it names it (`API is down` / `API is up`); otherwise it is neutral: `Pack — all up · check of 08:00` or `Pack — 1 down · check of 08:00`.

- `ALWAYS`: sent on every scheduled run; right after saving and on the warm-up after a restart, only if something changed.
- `CHANGES`: sent only on a run that **changed** the project (see the rule): once when a component goes down, and once when it comes back. While it stays down, nothing more is sent. The report is the full one (every component), with the changed ones marked in the title.
- Components without a url are left out of the report.
- The time in the title is the slot's, in the project's time zone (*my call*: today alerts use São Paulo time; the report uses the project's zone).
- The channel test message stays as it is.
- Changed components first, then the down ones, then the up ones, each group in the order of the boxes (*my call*).

Discord and e-mail keep their current formats (an embed and a simple e-mail); only the content changes. `AlertMessage`/`AlertText` become a report with a title and lines per component.

### API

- `ProjectRequest` and `ProjectResponse` get `schedule: {type, intervalMinutes, dailyTimes, timeZone}` and `reportMode`. Validation: interval in the list; 1 to 6 distinct times, `HH:MM`, minutes multiple of 5; a valid IANA zone; error messages in both languages (`validation.*`).
- `ProjectResponse` gets `lastCheckAt` and `nextCheckAt` (per project; null when it never ran / has nothing to check).
- `DashboardResponse.lastCheckAt` (global) goes away: with schedules per project, a global "last check" no longer means much.

### Screens

In the project modal (create and edit), a **Check** section; in the notifications modal, the **report** choice, next to the channels (*my call*: the schedule is about the project, the report mode is about the notices):

```
Check
  (•) Every [ 1 hour   ▾ ]        15 min · 30 min · 1 h · 2 h · 6 h · 12 h
  ( ) Every day at [06:00] [+ time]

Report                              (notifications modal)
  (•) When something goes down or comes back   ( ) Every check
```

The project card shows "last check 4 min ago · next at 07:00" instead of the global time in the top bar.

### Production

- `google-cloud/setup.sh` gets back a `scheduler` step: job `ward-check`, `*/5 * * * *`, `POST /internal/check` with the `X-Ward-Key` header, no retry.
- The `deploy` step drops `WARD_CHECK_SCHEDULED=true`.
- Cost: ~8,600 calls a month; each call without due projects takes milliseconds. Neon only wakes on status changes and cache reloads.
- Docs: `google-cloud/README.md` ("When the checks run"), the production diagram, backend README, routes and flow diagrams.

### Database

Migration `V2`: the new columns on `project`, with defaults for the existing rows. No new table.

## Left to the builder

- Class names and how the cache carries the schedule (a `MonitoredProject` with its components, or fields on `MonitoredComponent`).
- The exact wording of the report and of the screen texts, in both languages.
- How the screen shows the time-zone (probably not at all: it uses the browser's).
- Tests: slot calculation (interval, daily, time zones, the window between ticks, first tick), the retry rule, what counts as a change (including after a restart), report modes, validation, the new screen fields.
