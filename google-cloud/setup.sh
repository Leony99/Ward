#!/usr/bin/env bash
# Sets up Google Cloud for Ward: a single Cloud Run service (screens + API), the Cloud Scheduler job that ticks it
# every 5 minutes, and a budget with e-mail alerts.
# It is the record of everything created in the project, and it rebuilds production from scratch in a new project.
#
# Usage (from the repository root, with gcloud signed in):  bash google-cloud/setup.sh <step>
# Steps, in this order: project apis images secrets accounts github deploy scheduler budget
# Later, to turn on an optional feature on the running service: secrets accounts options
#
# Needs backend/.env.prod (not in git; template in backend/.env.prod.example) with GCP_PROJECT_ID, NEON_URL,
# GITHUB_CLIENT_ID, GITHUB_CLIENT_SECRET and WARD_ALLOWED_EMAILS. Optional (empty = off): RESEND_API_KEY, and
# GOOGLE_CLIENT_ID with GOOGLE_CLIENT_SECRET (both, or Google sign-in stays off).
# No step prints a secret: values go from the file straight to Secret Manager.

set -euo pipefail

REGION=us-central1                 # Cloud Run and Artifact Registry (the database is on Neon us-east-2)
GITHUB_REPO=Leony99/Ward
SERVICE=ward                       # Cloud Run service
IMAGE_REPO=ward                    # Artifact Registry repository
BUDGET=1                           # in the billing account's currency: any real charge sends an e-mail
RUN_ACCOUNT=ward-run               # identity of Ward while it runs
DEPLOY_ACCOUNT=github-deploy       # identity of GitHub Actions
CHECK_JOB=ward-check               # Cloud Scheduler job: the tick, every 5 minutes

# Reads a variable from backend/.env.prod
prod() { grep -E "^$1=" backend/.env.prod | head -1 | cut -d= -f2-; }

PROJECT=$(prod GCP_PROJECT_ID)
[ -n "$PROJECT" ] || { echo "Set GCP_PROJECT_ID in backend/.env.prod"; exit 1; }

sa() { echo "$1@$PROJECT.iam.gserviceaccount.com"; }
IMAGE_BASE="$REGION-docker.pkg.dev/$PROJECT/$IMAGE_REPO/$SERVICE"
gc() { gcloud --project="$PROJECT" --quiet "$@"; }

# Splits NEON_URL (postgresql://user:password@host/database?params) into NEON_USER, NEON_PASSWORD, NEON_HOST and NEON_DB.
# If it is the "pooled" string (host with -pooler), uses the direct address: Spring already has its own pool (Hikari).
neon() {
    local rest
    rest=$(prod NEON_URL)
    rest=${rest#postgresql://}
    NEON_USER=${rest%%:*}
    NEON_PASSWORD=${rest#*:}; NEON_PASSWORD=${NEON_PASSWORD%%@*}
    NEON_HOST=${rest#*@}; NEON_HOST=${NEON_HOST%%/*}; NEON_HOST=${NEON_HOST/-pooler./.}
    NEON_DB=${rest#*/}; NEON_DB=${NEON_DB%%\?*}
}

# Creates a secret, or adds a new version if it already exists and the value changed (running "secrets" again
# to add an optional feature must not add versions: each active one counts toward the free quota of 6)
store_secret() {
    local name=$1 value=$2
    if gc secrets describe "$name" >/dev/null 2>&1; then
        if [ "$(gc secrets versions access latest --secret="$name")" = "$value" ]; then
            echo "Secret [$name] unchanged."
            return
        fi
        printf %s "$value" | gc secrets versions add "$name" --data-file=-
    else
        printf %s "$value" | gc secrets create "$name" --replication-policy=automatic --data-file=-
    fi
}

# Google sign-in is on when both of its values are filled
google_on() { [ -n "$(prod GOOGLE_CLIENT_ID)" ] && [ -n "$(prod GOOGLE_CLIENT_SECRET)" ]; }

# The optional features that are filled in backend/.env.prod, as Cloud Run's NAME=secret:latest list (may be empty)
optional_secrets() {
    local list=()
    [ -z "$(prod RESEND_API_KEY)" ] || list+=("RESEND_API_KEY=ward-resend-api-key:latest")
    if google_on; then list+=("GOOGLE_CLIENT_SECRET=ward-google-client-secret:latest"); fi
    (IFS=,; echo "${list[*]}")
}

# Creates a secret with a random value only if it does not exist yet (never replaces it)
random_secret_once() {
    local name=$1 value=$2
    gc secrets describe "$name" >/dev/null 2>&1 || store_secret "$name" "$value"
}

step_project() {
    # A project of its own, apart from Pack's: Ward must stay up when what it watches goes down.
    # Same billing account (the first open one).
    local account
    gcloud projects describe "$PROJECT" >/dev/null 2>&1 || gcloud projects create "$PROJECT" --name="Ward"
    account=$(gcloud billing accounts list --filter=open=true --format='value(name)' --limit=1)
    account=${account#billingAccounts/}
    gcloud billing projects link "$PROJECT" --billing-account="$account"
}

step_apis() {
    # Turns on the Google services Ward uses (each one is enabled once per project)
    gc services enable \
        run.googleapis.com artifactregistry.googleapis.com secretmanager.googleapis.com \
        iam.googleapis.com iamcredentials.googleapis.com sts.googleapis.com \
        billingbudgets.googleapis.com cloudbilling.googleapis.com cloudscheduler.googleapis.com
}

step_images() {
    # Docker image repository, keeping only the 2 most recent (free quota: 0.5 GB)
    gc artifacts repositories create "$IMAGE_REPO" --repository-format=docker \
        --location="$REGION" --description="Ward images" || true
    gc artifacts repositories set-cleanup-policies "$IMAGE_REPO" --location="$REGION" \
        --policy=google-cloud/config/cleanup-images.json --no-dry-run
}

step_secrets() {
    neon
    store_secret ward-db-password "$NEON_PASSWORD"
    store_secret ward-github-client-secret "$(prod GITHUB_CLIENT_SECRET)"
    # optional: e-mail through Resend (without it, only Discord sends reports)
    if [ -n "$(prod RESEND_API_KEY)" ]; then
        store_secret ward-resend-api-key "$(prod RESEND_API_KEY)"
    fi
    # optional: sign in with Google
    if google_on; then
        store_secret ward-google-client-secret "$(prod GOOGLE_CLIENT_SECRET)"
    fi
    # Generated here, random; nobody needs to know them. Created only once:
    #   - the master key encrypts the alert targets in the database: a new one would make them unreadable;
    #   - the internal key protects POST /internal/check (for a Cloud Scheduler job later; Ward does not start without it).
    random_secret_once ward-master-key "$(openssl rand -base64 32 | tr -d '\n')"
    random_secret_once ward-internal-key "$(openssl rand -hex 32)"
}

step_accounts() {
    gc iam service-accounts create "$RUN_ACCOUNT" --display-name="Ward (Cloud Run)" || true
    gc iam service-accounts create "$DEPLOY_ACCOUNT" --display-name="GitHub Actions (deploy)" || true

    # Ward only reads its own secrets (the optional ones only exist when their feature is on)
    for s in ward-db-password ward-github-client-secret ward-master-key ward-internal-key ward-resend-api-key \n             ward-google-client-secret; do
        gc secrets describe "$s" >/dev/null 2>&1 || continue
        gc secrets add-iam-policy-binding "$s" --member="serviceAccount:$(sa $RUN_ACCOUNT)" \
            --role=roles/secretmanager.secretAccessor >/dev/null
    done

    # GitHub Actions pushes images and publishes revisions, but does not touch permissions
    gc artifacts repositories add-iam-policy-binding "$IMAGE_REPO" --location="$REGION" \
        --member="serviceAccount:$(sa $DEPLOY_ACCOUNT)" --role=roles/artifactregistry.writer >/dev/null
    gc projects add-iam-policy-binding "$PROJECT" --condition=None \
        --member="serviceAccount:$(sa $DEPLOY_ACCOUNT)" --role=roles/run.developer >/dev/null
    gc iam service-accounts add-iam-policy-binding "$(sa $RUN_ACCOUNT)" \
        --member="serviceAccount:$(sa $DEPLOY_ACCOUNT)" --role=roles/iam.serviceAccountUser >/dev/null
}

step_github() {
    # Workload Identity Federation: GitHub proves who it is with a short-lived token (OIDC), and Google trades it
    # for a few minutes of access. No key is stored on GitHub.
    local number
    number=$(gc projects describe "$PROJECT" --format='value(projectNumber)')
    # only accepts tokens from this repository AND from runs on main: a workflow on another branch
    # (or in a pull request) cannot get into Google Cloud, even from the same repository
    local condition="assertion.repository == '$GITHUB_REPO' && assertion.ref == 'refs/heads/main'"
    gc iam workload-identity-pools create github --location=global --display-name="GitHub Actions" || true
    gc iam workload-identity-pools providers create-oidc github --location=global \
        --workload-identity-pool=github --display-name="GitHub" \
        --issuer-uri=https://token.actions.githubusercontent.com \
        --attribute-mapping="google.subject=assertion.sub,attribute.repository=assertion.repository" \
        --attribute-condition="$condition" || true
    # if the provider already existed, makes sure it has the current condition
    gc iam workload-identity-pools providers update-oidc github --location=global \
        --workload-identity-pool=github --attribute-condition="$condition" >/dev/null
    # only this repository may act as the deploy account
    gc iam service-accounts add-iam-policy-binding "$(sa $DEPLOY_ACCOUNT)" \
        --role=roles/iam.workloadIdentityUser \
        --member="principalSet://iam.googleapis.com/projects/$number/locations/global/workloadIdentityPools/github/attribute.repository/$GITHUB_REPO" >/dev/null

    echo
    echo "Variables for GitHub (Settings → Secrets and variables → Actions → Variables):"
    echo "  GCP_PROJECT_ID   = $PROJECT"
    echo "  GCP_REGION       = $REGION"
    echo "  GCP_WIF_PROVIDER = projects/$number/locations/global/workloadIdentityPools/github/providers/github"
    echo "  GCP_DEPLOY_SA    = $(sa $DEPLOY_ACCOUNT)"
}

step_deploy() {
    # First deploy, made from here; the next ones are made by GitHub Actions (they only swap the image)
    local image="$IMAGE_BASE:initial" number url extra google
    neon
    extra=$(optional_secrets)
    # Without Google sign-in Spring still needs some value to start; the Google button then fails when clicked
    google="GOOGLE_CLIENT_ID=not-configured|GOOGLE_CLIENT_SECRET=not-configured"
    if google_on; then google="GOOGLE_CLIENT_ID=$(prod GOOGLE_CLIENT_ID)"; fi
    number=$(gc projects describe "$PROJECT" --format='value(projectNumber)')
    # Cloud Run's address is known before the first deploy: https://<service>-<project number>.<region>.run.app
    url="https://$SERVICE-$number.$REGION.run.app"

    docker build -t "$image" .
    gcloud auth print-access-token | docker login -u oauth2accesstoken --password-stdin "https://$REGION-docker.pkg.dev"
    docker push "$image"
    docker logout "https://$REGION-docker.pkg.dev"

    # "^|^" switches gcloud's separator from "," to "|": WARD_ALLOWED_EMAILS may have commas.
    # At most 1 instance: the ticks keep the components' state in memory.
    # The checks are triggered by the "scheduler" step (Cloud Scheduler), not by Ward itself.
    gc run deploy "$SERVICE" --image="$image" --region="$REGION" \
        --service-account="$(sa $RUN_ACCOUNT)" \
        --min-instances=0 --max-instances=1 --memory=1Gi --cpu=1 --cpu-boost \
        --timeout=60 --concurrency=80 \
        --set-env-vars="^|^DB_URL=jdbc:postgresql://$NEON_HOST/$NEON_DB?sslmode=require|DB_USERNAME=$NEON_USER|GITHUB_CLIENT_ID=$(prod GITHUB_CLIENT_ID)|$google|WARD_ALLOWED_EMAILS=$(prod WARD_ALLOWED_EMAILS)|WARD_DASHBOARD_URL=$url" \
        --set-secrets="DB_PASSWORD=ward-db-password:latest,GITHUB_CLIENT_SECRET=ward-github-client-secret:latest,WARD_MASTER_KEY=ward-master-key:latest,WARD_INTERNAL_KEY=ward-internal-key:latest${extra:+,$extra}" \
        --allow-unauthenticated

    echo
    echo "Ward is at $url"
    echo "GitHub OAuth App callback: $url/login/oauth2/code/github"
}

step_scheduler() {
    # The tick: POST /internal/check every 5 minutes, with the internal key in the X-Ward-Key header.
    # Each project runs on its own schedule (aligned to 5 minutes); a tick with nothing due takes milliseconds.
    # Cloud Run freezes the CPU between requests, so Ward cannot keep time by itself; this job is its clock.
    # No retry: a tick that failed is simply covered by the next one. 60 s deadline = Cloud Run's timeout.
    # The key goes straight from Secret Manager into the job, without being printed.
    local number url key
    number=$(gc projects describe "$PROJECT" --format='value(projectNumber)')
    url="https://$SERVICE-$number.$REGION.run.app/internal/check"
    key=$(gc secrets versions access latest --secret=ward-internal-key)
    if gc scheduler jobs describe "$CHECK_JOB" --location="$REGION" >/dev/null 2>&1; then
        gc scheduler jobs update http "$CHECK_JOB" --location="$REGION" \
            --schedule="*/5 * * * *" --time-zone="Etc/UTC" --uri="$url" --http-method=POST \
            --update-headers="X-Ward-Key=$key" --attempt-deadline=60s --max-retry-attempts=0 >/dev/null
    else
        gc scheduler jobs create http "$CHECK_JOB" --location="$REGION" \
            --schedule="*/5 * * * *" --time-zone="Etc/UTC" --uri="$url" --http-method=POST \
            --headers="X-Ward-Key=$key" --attempt-deadline=60s --max-retry-attempts=0 >/dev/null
    fi
    echo "Cloud Scheduler job $CHECK_JOB calls $url every 5 minutes"
}

step_options() {
    # Turns on, on the running service, the optional features filled in backend/.env.prod, without a new image:
    # e-mail through Resend (RESEND_API_KEY) and sign in with Google (GOOGLE_CLIENT_ID + GOOGLE_CLIENT_SECRET).
    # Run "secrets" and "accounts" first, so the secrets exist and Ward can read them. The CI deploys only swap
    # the image, so what this step sets stays.
    local extra args=()
    extra=$(optional_secrets)
    if [ -z "$extra" ]; then
        echo "Nothing to turn on: the optional values in backend/.env.prod are empty"
        return
    fi
    # Google: the real client id, and the secret comes from Secret Manager instead of the "not-configured" variable
    if google_on; then
        args+=(--update-env-vars="GOOGLE_CLIENT_ID=$(prod GOOGLE_CLIENT_ID)" --remove-env-vars=GOOGLE_CLIENT_SECRET)
    fi
    gc run services update "$SERVICE" --region="$REGION" --update-secrets="$extra" "${args[@]}"
}

step_budget() {
    # Budget on the project: it measures money charged (use inside the free quota costs zero).
    # E-mails to the billing account's admins at 50%, 90% and 100%. It does NOT turn Ward off: on Google Cloud
    # a budget only warns, and the billing data arrives hours late.
    local account currency existing
    account=$(gc billing projects describe "$PROJECT" --format='value(billingAccountName)')
    account=${account#billingAccounts/}
    currency=$(gc billing accounts describe "$account" --format='value(currencyCode)')
    existing=$(gc billing budgets list --billing-account="$account" --billing-project="$PROJECT" \
        --filter='displayName="ward"' --format='value(name)')
    if [ -n "$existing" ]; then
        gc billing budgets update "$existing" --billing-project="$PROJECT" --budget-amount="$BUDGET$currency"
    else
        gc billing budgets create --billing-account="$account" --billing-project="$PROJECT" \
            --display-name="ward" --budget-amount="$BUDGET$currency" \
            --filter-projects="projects/$PROJECT" \
            --threshold-rule=percent=0.5 --threshold-rule=percent=0.9 --threshold-rule=percent=1.0
    fi
}

step=${1:-}
case "$step" in
    project|apis|images|secrets|accounts|github|deploy|scheduler|budget|options) "step_$step" ;;
    *) echo "Usage: bash google-cloud/setup.sh <project|apis|images|secrets|accounts|github|deploy|scheduler|budget|options>"; exit 1 ;;
esac
