# Ward: production (Google Cloud + Neon)

How Ward runs in production, what it costs and how to rebuild it. Everything created there is recorded in
[`setup.sh`](setup.sh): when production changes, `setup.sh` changes too. Diagram:
[production.svg](../docs/google-cloud/production.svg); the whole project: [architecture.svg](../docs/architecture.svg).

| Piece | Where | What it does |
|---|---|---|
| Cloud Run `ward` | `us-central1` | One container with the screens and the API, **at most 1 instance** (the status lives in memory) |
| Cloud Scheduler `ward-check` | `us-central1` | The clock: `POST /internal/check` every 5 min, with a Google ID token for `ward-scheduler`; no retry (the next tick covers a failed one) |
| Secret Manager | project `ward` | The database password, GitHub's secret, the master key, the internal key; optionally Resend's key and Google's secret |
| Artifact Registry `ward` | `us-central1` | One image per commit; only the 2 latest are kept ([cleanup policy](config/cleanup-images.json)) |
| Neon `ward` | AWS `us-east-2` | Ward's PostgreSQL; it sleeps when idle |
| Budget `ward` | billing account | 1 (in the account's currency), with e-mails at 50%, 90% and 100% |

**Why an external clock:** Cloud Run freezes the CPU between requests, so a timer inside Ward cannot be trusted;
"CPU always on" would cost about US$45 a month, and the Scheduler job is free. **Why these regions:** `us-central1`
is among the cheapest, and a check takes the same time from there. **Why Neon:** free and always available.

## What setup.sh creates

From the repository root, with `gcloud` signed in ([TOOLS.md](../docs/TOOLS.md#gcloud)): `bash google-cloud/setup.sh <step>`.
No step prints a secret: the values go from `backend/.env.prod` straight to Secret Manager.

| Step | What it does |
|---|---|
| `project` | The Google Cloud project, linked to the billing account |
| `apis` | Turns on Cloud Run, Artifact Registry, Secret Manager, IAM, Billing and Cloud Scheduler |
| `images` | The image repository, with its cleanup policy |
| `secrets` | Sends the secrets (a new version only when a value changed); makes the master and internal keys once |
| `accounts` | `ward-run` (reads only its secrets), `github-deploy` (publishes the `ward` service only) and `ward-scheduler` (the tick's identity) |
| `github` | Workload Identity Federation for this repository (by id) on `main`; prints the 4 variables for GitHub |
| `deploy` | Builds and pushes the image and makes the first deploy (database with `verify-full`, only the scheduler's token opens the tick) |
| `scheduler` | The `ward-check` job, every 5 min in UTC, with the OIDC token |
| `security` | Brings a production older than the security review (2026-11-27) up to date, without a new image |
| `budget` | The budget with its e-mails |
| `options` | Later: turns on e-mail (Resend) and Google sign-in from `backend/.env.prod`, without a new image |

**From scratch:** create the Neon project `ward` in AWS us-east-2; `cp backend/.env.prod.example backend/.env.prod` and
fill it in; run `project`, `apis`, `images`; create a GitHub OAuth App (callback
`https://ward-<project number>.us-central1.run.app/login/oauth2/code/github`); run `secrets`, `accounts`, `github` and
copy its 4 variables to GitHub (Settings → Secrets and variables → Actions → Variables); run `deploy`, `scheduler`,
`budget`. Check that `/actuator/health/liveness` answers 200 and that `ward-check` succeeds every 5 minutes.

**Everyday deploys** go through the [CI/CD](../.github/workflows/README.md): it swaps only the image; memory, limits,
variables and secrets stay as `setup.sh` left them.

## Costs

Google's free quota is per billing account, shared by every project on it.

| Service | Free a month | Ward |
|---|---|---|
| Cloud Run | 2 million requests, 180,000 vCPU-s, 360,000 GiB-s | ~8,600 ticks (one every 5 min, milliseconds when nothing is due) and the dashboard visits |
| Cloud Scheduler | 3 jobs | 1 |
| Secret Manager | 6 active versions | 4, plus 1 each for e-mail and Google sign-in |
| Artifact Registry | 0.5 GB | 2 images |

The budget **stops nothing**: it sends e-mails, hours late. The ceiling is the single instance.

## Care

- **Google sign-in and e-mail are off in production.** Google: Google Auth Platform → Branding, Audience (External),
  Clients → Web application with the callback `…/login/oauth2/code/google`; then the client id and secret in
  `backend/.env.prod` and the steps `secrets`, `accounts`, `options`. E-mail: a Resend key ("Sending access") in
  `RESEND_API_KEY`, then the same steps. Without a verified domain Resend only delivers to its own account's e-mail.
- **A `gcloud` bug:** `scheduler jobs update http --remove-headers` crashes; `setup.sh` uses `--clear-headers`.
- **A new master key** would make every stored key and alert target unreadable: `secrets` makes it only once.
