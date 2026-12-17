# AGENTS.md — context to carry on Ward

Ward watches applications: one card per project, one box per provider the project runs on (Google Cloud, Cloudflare,
Neon), and inside each box the products Ward finds through the provider's API, each green, yellow or red. Reports go by
e-mail or Discord. What it is, how to run it and how it works: [README.md](README.md).

Owner: Leony Costa, building a portfolio for junior Java backend jobs. **Talk to him in Portuguese**; code, comments,
database, API and every document are in **English**. Screens and reports are bilingual (en, pt-BR).

## Getting oriented

1. [README.md](README.md): the entry page — the parts, how to run, the CI/CD, the documents, next steps.
2. The parts: [backend](backend/README.md) (the two-layer check, the providers, the tick, the reports),
   [frontend](frontend/README.md) (the pages), [google-cloud](google-cloud/README.md) and its
   [setup.sh](google-cloud/setup.sh) (production; `setup.sh` is the record of everything created there),
   [CI/CD](.github/workflows/README.md).
3. [docs/architecture.svg](docs/architecture.svg) (the whole project), [docs/SECURITY.md](docs/SECURITY.md) (every
   defense and where it is), [docs/TOOLS.md](docs/TOOLS.md) (gcloud temporary only, Docker, Python for the diagrams).
4. Diagrams: `docs/backend/`, `docs/frontend/`, `docs/google-cloud/` (`.svg`). Their generators sit beside them in
   `docs/<part>/generators/`, **out of git** (each has its own copy of `svg.py`). `architecture.svg` has no generator:
   edit it by hand.

Where things live in the code:

- A provider = a `Provider` bean in `backend/.../provider/<name>/` (`inspect` finds the products and reads their status in
  one call) + its catalog `backend/src/main/resources/catalog/<key>.json` (every product of its status page, how each is
  found, its states, what is `notDetectable` and why). A new provider = a new package + a new catalog; nothing else changes.
- The tick: `check/CheckService` (`tick()`, `checkNow`), `DueProjects`, `StatusRule`, `CurrentState`, `alert/ReportPolicy`.
- Texts: `frontend/src/i18n/{en,pt-BR}.json` (screens) and `backend/src/main/resources/messages{,_pt_BR}.properties`
  (API errors, provider details, reports).

## Decisions and why

- **The box is the provider, the rows are its products**, named by product ("Google Cloud Run"), never by the user's
  resource ("shop-api"). No arrows yet. No hand-made boxes.
- **Ward is an independent, general service**: decide coverage and priorities for any user of a provider (every
  product of its status page), never for one app it happens to watch.
- **Keys can only read**, created in the user's own account: nothing links the user's account to Ward (Leony refused
  giving Ward's own account IAM access). The same shape for every provider: a read-only key/connection + a guide.
  Google: service account JSON key, roles by allow-list (Cloud Asset Viewer, Browser) on every resource. Cloudflare: API
  token, permissions by allow-list. Neon: a direct connection string for a read-only Postgres user (Neon API keys cannot
  be made read-only), checked on validation and on every reading.
- **Two layers per product:** layer 1 the provider's public status page (incident on this product, in its region);
  layer 2 the project itself (Google: billing, then each resource's state from the inventory; Cloudflare: each product's
  own list; Neon: the connection). A product "with a state" = the worst resource decides; "no state" = exists + no
  incident (+ billing on) = up. What the provider creates by itself is **background**: never red, at most yellow.
- **Status lives in memory**, the database keeps only changes (`status_event`): writing on every tick would keep Neon
  awake and spend its free hours. Hence **at most 1 Cloud Run instance**.
- **One Cloud Run service** (the React build inside the Spring jar) in its own GCP project, `us-central1`; Neon
  `us-east-2`.
- **The clock is Cloud Scheduler** (`ward-check`, every 5 min, `POST /internal/check` with a Google OIDC token for
  `ward-scheduler`), because Cloud Run freezes the CPU between requests. Locally, `ScheduledCheck` ticks every minute.
- **Sign-in only with GitHub and Google** (no password, no plan for one). No limit on projects (limits only if it becomes
  a SaaS, by plan).
- **Reports:** `CHANGES` (default) or `ALWAYS` (every scheduled check). Saving a project, a restart or ↻ send only on a
  change, even in `ALWAYS`. Titles state the status ("is down", "is up"), never "fell"/"came back"; keep "down since".
- **Look:** dark, with cyan accents.
- **Encrypted values** (keys, alert targets) are AES-GCM tied to their place (owner + provider, project + channel) as
  associated data.

## Rules and pitfalls

- **Git:** before any git work, ask Leony **the branch and how to commit, together**. Never push or merge unless he
  asks. A PR "with everything together" = squash merge. `gh` is not installed: the GitHub API was used with the git
  credential (`git credential fill`), never printing the token.
- **Secrets:** never print `.env`, `.env.prod`, tokens or passwords. Grep a value's *name*, not its contents.
- **Docker:** `docker compose stop`, never `down`.
- **No tools left installed:** gcloud is downloaded to a temp folder, with `CLOUDSDK_CONFIG` inside it, then
  `gcloud auth revoke --all` and the folder deleted (docs/TOOLS.md). A process over a minute (a download, a render)
  shows its progress in the conversation, once a minute (Leony's global rule; no progress window any more).
- **Docs in the same task**, following Leony's documentation skill: short READMEs (one per part, details in the
  code, the diagrams and here), every other text in `docs/`, diagrams in `docs/<part>/`; `SECURITY.md` changes with
  every protection; regenerate an SVG with `python docs/<part>/generators/gen_*.py` from the repo root. Update this
  file at the end of every task that changes a decision, a rule, the state or the next steps.
- **Flyway migrations are never edited**, not even a comment: production checks each applied file's checksum and
  would not start. A change is a new migration.
- **Bilingual:** every new text needs both languages (both JSON files, both `messages*.properties`); tests assert
  English and have a pt-BR test for each surface.
- **Backend tests vs. a running backend:** both use `backend/target/`; tests run while `spring-boot:run` (or VS Code's
  Java) is up fail with ClassNotFoundException. Stop the backend (also its forked `java.exe`
  `com.leonycosta.ward.WardApplication`), run `./mvnw clean test`, then start it again. Docker Desktop must be on
  (Testcontainers).
- **Frontend tests:** `npm test` (runs `scripts/test.mjs`); `npx vitest` directly fails. Also `npx tsc --noEmit`, `npm run lint`.
- **Neon:** `/actuator/health/liveness` does not touch the database; `/actuator/health` does (and needs a login). A Neon
  check connects and wakes the user's database: checking more often spends their hours.
- **Spring Session** ignores `server.servlet.session.timeout`: the real timeout is `spring.session.timeout` (7d).
- **gcloud bug:** `scheduler jobs update http --remove-headers` crashes (TypeError); `setup.sh` uses `--clear-headers`.
- **Shell scripts:** a Bash heredoc holding other heredocs breaks; write helper scripts to the scratchpad instead.
- Work task by task inline (no subagent per task unless Leony asks), showing each step; questions from him are only
  answered, without acting.

## State (2026-12-17)

- **In production** since 2026-11-24: GCP project `ward-515708`, https://ward-833046235715.us-central1.run.app.
  Every push to `main` deploys through CI (tests, image + Trivy, deploy of that same image).
- Providers done: Google Cloud, Cloudflare, Neon (with the Providers, How Ward works and How to get a key pages).
- **Security review (2026-11-27)**: 17 findings fixed and deployed (`fa6fc13`); `setup.sh accounts/github/scheduler/
  security` run on 2026-11-28. Ticks use the OIDC token and answer 200. `github-deploy` has `run.developer` on the
  `ward` service only, and the CI deploy of `07b3531` (2026-11-28) went through with it.
- The repository is public: CodeQL runs on every push (it would be skipped on a private repo).

## Next steps

- The plan's open risks, to go through now that it works: a repeated product, a provider removed mid-tick, a connection
  without a bean, a provider with no products, a slow provider.
- Ideas Leony kept: arrows between services (Workers → Cloud Run); more providers (Vercel, Supabase, AWS, Azure,
  Oracle…); connect a whole Google organization; find the providers from the repository or the site's link; WhatsApp
  (shown as "soon"), Telegram.
- Phase 3: several accounts and a public status page per project. Phase 4 (only if there is interest): plans and
  payment, checks from several regions.

## Recent important changes

- 2026-12-17 — Trivy failed the deploy on 16 new HIGH CVEs in the base image's Alpine packages (the pinned digest is a
  snapshot; eclipse-temurin had not rebuilt it): the final stage now runs `apk upgrade --no-cache`.

- 2026-12-17 — Docs follow Leony's documentation skill: short READMEs, `docs/` for every other text and diagram
  (`SECURITY.md`, `TOOLS.md`, a hand-drawn `architecture.svg`), the generators out of git, a README for the CI/CD.
- 2026-11-30 — Reports read like the dashboard: one line per provider with the icon of its worst status, and under it,
  indented (no-break spaces, which Discord keeps), each product with news or a problem; a blank line after the title
  (a zero-width line on Discord) and before the dashboard link; the title is only "<project> · check of HH:MM" when
  nothing is down or has a warning; "1 warning" in the singular.
- 2026-11-28 — Key steps rewritten as short orders (Leony: no explanations, a plain step-by-step); long references behind
  "See …" (`KeyTable`): Cloudflare's permission per product (`CLOUDFLARE_PERMISSIONS`, checked against the catalog by
  `keys.test.ts`), Google's two roles, what Ward checks in Neon. Grids in the project modal use `grid-cols-1` so wide
  content (code, tables) never pushes past its panel.
- 2026-11-28 — How Ward works lost the "What each provider covers" table; its layer cards are Providers' (`LayerCard`).
  Old specs/plans (`docs/superpowers`) and the first sketch removed: this file replaces them as the record of decisions.
- 2026-11-28 — Production brought up to the security review: scheduler by OIDC token, WIF by repository id, Neon with
  `verify-full`, deploy role on the service only.
- 2026-11-27 — Security review: read-only by allow-list at every provider, encryption tied to its place, CSP, rate and
  size limits, sessions of 7 days with "sign out everywhere", dead HTTP checker removed.
- 2026-11-27 — Layer 2 by state for every provider; catalogs moved to JSON files; background products; Providers page
  with tabs.
- 2026-11-26/27 — One status rule (green/yellow/red) for all; Cloudflare (resources ticked per project); Neon by direct
  read-only connection.
- 2026-11-25 — Two-layer check (status page, then the project).
- 2026-11-24 — Phase 2: the box is the provider; Google Cloud first; production on Google Cloud.
- 2026-11-21 — Per-project schedules and reports; region moved to `us-central1` / Neon `us-east-2`.
