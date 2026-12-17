# External tools

The tools each part of Ward needs to run, develop or update it, and how to use them without leaving anything installed.

| Part | External tools |
|---|---|
| [Backend](#backend) | Docker Desktop (the Maven comes with the project, in `mvnw`) |
| Frontend | None besides Node.js |
| [Production (Google Cloud)](#production-google-cloud) | `gcloud` |
| [Documentation](#documentation) | Python, only to update the diagrams |

A tool used once, to check something during a task, does not go here.

## Backend

### Docker Desktop

Runs containers on the computer. The backend needs it for:

- the **tests**: they start a disposable PostgreSQL (Testcontainers);
- the **development database** (`backend/docker-compose.yml`, port 5433);
- building the **production image** (`docker build -t ward .`, from the repository root) to test it before a deploy.

**Install:** docker.com/products/docker-desktop (on Windows it uses WSL 2). It must be **open** while the tests or the
database run.

**Use:**

```bash
cd backend
docker compose up -d db       # turns the database on
docker compose stop           # turns it off, keeping the data (never "down", which removes the container)
```

**Remove:** Windows Settings → Apps → Docker Desktop → Uninstall. The development data (the `ward_ward-db-data` volume)
goes with it.

## Production (Google Cloud)

### gcloud

Google Cloud's command line. Production needs it to:

- build production from scratch or change it, step by step, with [`setup.sh`](../google-cloud/setup.sh) (the steps
  are in the [production README](../google-cloud/README.md#what-setupsh-creates));
- change a setting (memory, limits, variables, permissions). Then update `setup.sh`, which is the record of everything.

Everyday deploys do not need it: the [CI/CD](../.github/workflows/README.md) publishes by itself.

**A short command:** paste it in the **Cloud Shell** (the `>_` button at the top of the Google Cloud console), which
already has `gcloud` signed in.

**`setup.sh` on the computer, without installing** (it reads `backend/.env.prod`, which only exists there; `deploy` also
uses Docker Desktop):

1. Download the official `.zip` with bundled Python (`google-cloud-cli-windows-x86_64-bundled-python.zip`, about
   100 MB) and unzip it in a temporary folder, outside the project. Do not run the installer.
2. Point `CLOUDSDK_CONFIG` to a folder inside that temporary folder, so the sign-in does not go to `%APPDATA%`.
3. `gcloud auth login`, with the Google account in the browser.
4. From the repository root: `bash google-cloud/setup.sh <step>`.
5. **Remove:** `gcloud auth revoke --all`, then delete the whole temporary folder.

## Documentation

### Python

Runs the generators of the `.svg` diagrams. Only needed to **update a diagram** after the code changed; running and
testing Ward does not need it. The generators use only the standard library (no `pip install`).

The generators live next to their diagrams, in `docs/<part>/generators/`, and stay **out of git** (each folder has its
own copy of the drawing base `svg.py`). The [`architecture.svg`](architecture.svg) has no generator: edit it directly.

**Use (from the repository root):**

```bash
python docs/backend/generators/gen_flow.py        # and gen_routes, gen_erd, gen_folder_structure, gen_package_structure
python docs/frontend/generators/gen_flow.py       # and gen_routes, gen_folder_structure
python docs/google-cloud/generators/gen_production.py
```

**Install and remove:** python.org/downloads (tick "Add to PATH"); remove it in Windows Settings → Apps.
