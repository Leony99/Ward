# External tools

Tools Ward **needs** to run, develop or go to production, besides Java, Node and Maven (which comes with the project, in `mvnw`). The project's rule: nothing stays installed for no reason. Each tool has what it is, what it is for here, how to install it only while in use, how to use it and how to remove it.

## Contents

- [Docker Desktop](#docker-desktop)
- [Google Cloud CLI (gcloud)](#google-cloud-cli-gcloud)
- [Python (only for the diagrams)](#python-only-for-the-diagrams)

## Docker Desktop

**What it is:** runs containers on your computer.

**What Ward needs it for:**

- the **backend tests** start a disposable PostgreSQL in a container (Testcontainers);
- the **development database** runs in a container (`backend/docker-compose.yml`, port 5433);
- building the **production image** (`docker build -t ward .`) to test before deploying.

**Install:** docker.com/products/docker-desktop. On Windows, it uses WSL 2. It must be **open** while you run the tests or the database.

**Use:**

```bash
cd backend
docker compose up -d db       # turns the database on
docker compose stop           # turns it off, keeping the container and the data (never "down", which removes the container)
```

**Remove:** Windows Settings → Apps → Docker Desktop → Uninstall. The development database data lives in the `ward_ward-db-data` volume, which goes along.

## Google Cloud CLI (gcloud)

**What it is:** Google Cloud's command line.

**What Ward needs it for:** setting up and changing production, through [google-cloud/setup.sh](google-cloud/setup.sh), step by step (`project apis images secrets accounts github deploy scheduler budget`, and `options` later; what each one does is in [google-cloud/README.md](google-cloud/README.md#what-setupsh-creates)):

- the project, the secrets in **Secret Manager** and the accounts;
- the first deploy to **Cloud Run** (`us-central1`, at most 1 instance);
- the **Cloud Scheduler** job that ticks Ward every 5 minutes;
- the budget with e-mail alerts.

When a setting changes (memory, limits, variables, permissions), run the `gcloud` command for it and then update `setup.sh`, so it stays the record of everything. Everyday deploys go out through CI (GitHub Actions), without gcloud on your computer.

**Easiest way: Cloud Shell.** The `>_` button at the top of the Google Cloud console opens a terminal that already has gcloud signed in. Nothing goes to the computer. It is good for short commands.

**Running setup.sh on the computer, without installing:** `setup.sh` reads `backend/.env.prod`, which only exists on the computer, and the `deploy` step uses Docker Desktop.

1. **Download** the official `.zip` with bundled Python (`google-cloud-cli-windows-x86_64-bundled-python.zip`, about 100 MB) and unzip it to a temporary folder outside the project. Do not run the installer: that way nothing goes into the Windows PATH, the registry or "Installed apps".
2. **Isolate the settings:** point the `CLOUDSDK_CONFIG` variable to a folder inside that same temporary folder. The login and the settings live there, and not in `%APPDATA%\gcloud`.
3. **Sign in:** `gcloud auth login`, with the Google account in the browser.
4. **Use:** from the repository root, `bash google-cloud/setup.sh <step>`.
5. **Remove:** `gcloud auth revoke` to revoke the login, then delete the whole temporary folder (program, settings and credentials).

## Python (only for the diagrams)

**What it is:** the language of the `.svg` diagram generators (`backend/docs/generators`, `frontend/docs/generators`, `google-cloud/docs/generators`; each folder has its own copy of the drawing base, `svg.py`).

**What Ward needs it for:** only to **update the diagrams** when the code changes. Running and testing Ward does not need Python. The generators only use the standard library, no `pip install`.

**Use (from the project root):**

```bash
python backend/docs/generators/gen_flow.py
python backend/docs/generators/gen_routes.py
python backend/docs/generators/gen_erd.py
python backend/docs/generators/gen_folder_structure.py
python backend/docs/generators/gen_package_structure.py
python frontend/docs/generators/gen_flow.py
python frontend/docs/generators/gen_routes.py
python frontend/docs/generators/gen_folder_structure.py
python google-cloud/docs/generators/gen_production.py
```

**Install and remove:** python.org/downloads (check "Add to PATH"); remove in Windows Settings → Apps.
