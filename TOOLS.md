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

**What Ward needs it for:** setting up and updating production, once and whenever something changes:

- creating the secrets in **Secret Manager** (database, GitHub, Google, Ward's keys, Resend);
- making the first deploy to **Cloud Run** (`southamerica-east1`, at most 1 instance);
- creating the **Cloud Scheduler** job that calls `POST /internal/check` every minute.

After that, everyday deploys go out through CI (GitHub Actions), without gcloud on your computer.

**Install only while in use:** cloud.google.com/sdk/docs/install. On Windows, download the installer or, without installing anything, use **Cloud Shell** (the terminal in the Google Cloud console, in the browser), which already comes with gcloud.

```bash
gcloud auth login
gcloud config set project YOUR_PROJECT
```

**Use (production summary; the full step by step is done in the production stage):**

```bash
# 1. Secrets (one example; repeat for each value of the production .env)
printf '%s' "value" | gcloud secrets create WARD_INTERNAL_KEY --data-file=-

# 2. Deploy from the code (uses the root Dockerfile)
gcloud run deploy ward --source . --region southamerica-east1 --max-instances 1 \
  --set-secrets "WARD_INTERNAL_KEY=WARD_INTERNAL_KEY:latest,..."

# 3. The checker every minute
gcloud scheduler jobs create http ward-check --location southamerica-east1 \
  --schedule "* * * * *" --http-method POST --uri "https://<ward-url>/internal/check" \
  --headers "X-Ward-Key=<the same key as the secret>"
```

**Remove:** Windows Settings → Apps → Google Cloud SDK → Uninstall. Also delete the `%APPDATA%\gcloud` folder, where the login and settings live. If you used Cloud Shell, there is nothing to remove.

## Python (only for the diagrams)

**What it is:** the language of the `.svg` diagram generators (`backend/docs/generators`, `frontend/docs/generators` and the shared base in `docs/generators/svg.py`).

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
```

**Install and remove:** python.org/downloads (check "Add to PATH"); remove in Windows Settings → Apps.
