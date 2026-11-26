# Google Cloud provider — design

Date: 2026-11-24. Status: approved by Leony (2026-11-24). Branch: `feature/provider-map` (ships together with the base).
Builds on: `2026-11-24-provider-map-design.md` (the `Provider` contract, boxes and products).

## Intent

The first real provider. A person connects a Google Cloud project to a Ward project; Ward finds the products of that Google Cloud project by itself (Cloud Asset Inventory) and shows Cloud Run and Cloud Scheduler with a real status, the rest as "exists".

Why: it is Pack's API platform, and it proves the provider contract with a real API.

## Decisions taken with Leony

- **A read-only service account key, not Ward's own identity.** Leony does not want any link between Ward's infrastructure and the projects people register: each person creates a service account in their own project and gives Ward its JSON key. (Adding Ward's service account to their IAM was rejected for that reason.)
- **Inventory as discovery** (Cloud Asset Inventory). Connecting a whole organization is an idea for later.
- **A step-by-step guide on screen** when the person picks Google Cloud, with every care: encryption, read-only roles, refuse a key with too much permission.
- One commit for the whole Google Cloud work.

## The guide (in the project modal)

Choosing "Google Cloud" in "+ Provider" opens a guide inside the providers panel instead of adding a row right away:

1. **Turn on the Cloud Asset API** in the project (link: `https://console.cloud.google.com/apis/library/cloudasset.googleapis.com`).
2. **Create a service account** (IAM & Admin → Service accounts → Create), e.g. `ward-reader`.
3. **Give it only these roles:** Cloud Asset Viewer (`roles/cloudasset.viewer`), Cloud Run Viewer (`roles/run.viewer`), Cloud Scheduler Viewer (`roles/cloudscheduler.viewer`). Nothing else: Ward refuses keys that can change things or read secret values.
4. **Create a JSON key** (the account → Keys → Add key → JSON) and download it.
5. **Send the file** (file picker, or paste its content) → "Check key".

Also shown: the same setup as copyable `gcloud` commands, and a note for organizations ("since 2024 new organizations block key creation by default; an admin can turn off the policy *Disable service account key creation* for this project"). After "Check key": the account (`project id · client email`) and "Connect", or the problems, translated.

## Validation (backend, on "Check key" and again on save)

Never trust the screen: the project save validates again.

1. **Shape:** JSON at most 10 KB; `type` = `service_account`; `project_id`, `client_email`, `private_key` present; `token_uri` exactly `https://oauth2.googleapis.com/token` (a forged key must not make Ward call another address; the tests configure the allowed token address). Otherwise `key.invalid`.
2. **Token:** the OAuth 2.0 service-account flow (a JWT signed with the key's RSA private key, exchanged at `token_uri`), scope `https://www.googleapis.com/auth/cloud-platform.read-only`. Refused → `key.refused` with Google's reason. Done with the JDK (`java.security`), without `google-auth-library`: it is about 40 lines, adds no dependency and keeps the called address under Ward's control (builder's call, recorded).
3. **Permissions:** `POST https://cloudresourcemanager.googleapis.com/v1/projects/{project}:testIamPermissions` (any identity may test its own permissions).
   - **Required** (missing → `key.missing`, naming the role): `cloudasset.assets.searchAllResources` (Cloud Asset Viewer), `run.services.get` and `run.services.list` (Cloud Run Viewer), `cloudscheduler.jobs.get` and `cloudscheduler.jobs.list` (Cloud Scheduler Viewer).
   - **Forbidden** (any granted → `key.too-much`, listing them): writing or deleting (`run.services.update`, `run.services.delete`, `run.services.create`, `cloudscheduler.jobs.update`, `cloudscheduler.jobs.delete`, `cloudscheduler.jobs.run`, `storage.buckets.delete`, `storage.objects.create`, `storage.objects.delete`, `compute.instances.delete`, `cloudsql.instances.update`, `cloudsql.instances.delete`, `artifactregistry.repositories.delete`, `resourcemanager.projects.delete`), access control (`resourcemanager.projects.setIamPolicy`, `iam.serviceAccountKeys.create`, `iam.serviceAccounts.actAs`, `iam.roles.create`), and reading people's data (`secretmanager.versions.access`, `storage.objects.get`).
4. **The API is on:** one `searchAllResources` call; `SERVICE_DISABLED` → `key.asset-api-off` with the link of step 1.

Result: `{account, problems: [{code, args}]}`; no problems = valid. `account` = `"<project_id> · <client_email>"`.

## Keeping the key

- `project_provider` gets `credentials BYTEA` (AES-GCM through `Encryptor`, the master key outside the database) and `account VARCHAR(200)`. Flyway V6.
- The key never leaves the server again and is never logged: the API returns only `account`. To replace it, the person sends another key (validated the same way).
- A provider that needs credentials cannot be connected without a valid key (400 with the problems).

## What Ward reads on each run

Per connection: one token (cached in memory until shortly before it expires), then:

1. **Discovery:** `GET https://cloudasset.googleapis.com/v1/projects/{project}:searchAllResources` with `assetTypes` limited to the known products (all pages). Each result's `name` (`//run.googleapis.com/projects/p/locations/us-central1/services/pack-api`) gives the resource name (last segment) and its path.
2. **Products** (in this order; only the ones with resources appear):

   | Asset type | Product | Status |
   |---|---|---|
   | `run.googleapis.com/Service` | Google Cloud Run | read (below) |
   | `cloudscheduler.googleapis.com/Job` | Cloud Scheduler | read (below) |
   | `run.googleapis.com/Job` | Cloud Run Jobs | exists |
   | `cloudfunctions.googleapis.com/CloudFunction`, `cloudfunctions.googleapis.com/Function` | Cloud Functions | exists |
   | `sqladmin.googleapis.com/Instance` | Cloud SQL | exists |
   | `storage.googleapis.com/Bucket` | Cloud Storage | exists |
   | `secretmanager.googleapis.com/Secret` | Secret Manager | exists |
   | `artifactregistry.googleapis.com/Repository` | Artifact Registry | exists |
   | `pubsub.googleapis.com/Topic` | Pub/Sub | exists |
   | `cloudtasks.googleapis.com/Queue` | Cloud Tasks | exists |
   | `firestore.googleapis.com/Database` | Firestore | exists |
   | `compute.googleapis.com/Instance` | Compute Engine | exists |
   | `bigquery.googleapis.com/Dataset` | BigQuery | exists |

3. **Cloud Run:** for each service, `GET https://run.googleapis.com/v2/{path}`. `terminalCondition.state` = `CONDITION_SUCCEEDED` → up; anything else → down, detail `detail.run-not-ready` with the service and `terminalCondition.message`. The product is down if any service is down (the detail names the first one); up otherwise, detail `detail.run-revision` with the latest ready revision when there is one service.
4. **Cloud Scheduler:** for each job, `GET https://cloudscheduler.googleapis.com/v1/{path}`. The last attempt failed (`status.code` present and not 0) → down, `detail.job-failed` with the job and the code; `state` `PAUSED` → up with `detail.job-paused`; otherwise up. Product down if any job is down.
5. A call that fails (401/403/5xx/timeout) throws → the box is "no access" (already built), with Google's reason.

## API changes

- `GET /api/providers` → `[{key, name, needsCredentials}]`.
- `POST /api/providers/{key}/validate` `{credentials}` → `{account, problems}` (200 even with problems; 404 for an unknown key).
- `ProjectRequest.providers` → `[{provider, credentials}]`: `credentials` only for a new connection or to replace the key (null = keep).
- `ProviderResponse` gets `account`.

## The provider contract grows

`Provider` gets `default boolean needsCredentials()` (false) and `default Validation validate(String credentials)` (valid, no account); `ProviderConnection` gets `credentials` (decrypted, null when none). The fake providers stay without credentials.

## Testing

- Validation and reading against a fake Google (OkHttp `MockWebServer`) with a test key generated in the test (real RSA key, `token_uri` pointing to the fake server, allowed through a test property): every problem (bad shape, wrong `token_uri`, token refused, missing role, too much permission, API off), and the reading (products grouped and ordered, Cloud Run ready / not ready, Scheduler failed / paused, a 403 → exception).
- Projects: connecting without a key → 400; with a valid key → stored encrypted (the column is not the plain key), `account` returned; editing without credentials keeps the key.
- Screen: the guide opens on choosing Google Cloud; "Check key" shows the account or the translated problems; only a checked key can be connected; a connected row shows the account and "Replace key".

## Not now

Organization-wide connection, discovery from the repository or the site, arrows, an HTTP check on the Cloud Run address, statuses for the "exists" products.

## Left to the builder

Class names, the token cache details, the exact texts within the style above.

## After the first real key (2026-11-25)

Tested with a real key on the Pack's project. Three differences from the fake Google, fixed:

- **Scope:** the Cloud Asset API refuses `cloud-platform.read-only` (403 "insufficient authentication scopes"); the token now asks for `cloud-platform`. The key stays read-only through its roles, which step 3 checks.
- **Cloud Resource Manager API:** `testIamPermissions` needs it on in the person's project. The guide turns on both APIs, and `SERVICE_DISABLED` there → `key.resource-manager-off`.
- **The key's id:** people paste the 40-character id the console lists instead of the file → `key.key-id`. The guide also says, in bold, "not Admin, Developer or Editor": the first key was refused for Cloud Run and Cloud Scheduler admin roles picked by mistake in the role search.
