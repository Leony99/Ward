# Security

What protects Ward and the keys people give it: each attack, the defense and where it lives in the code, the known
limits and what to check when changing something.

```
 browser ──https──► Cloud Run: Ward (screens + API) ──TLS verify-full──► Neon (Ward's database)
                     CSP, CSRF, session cookie,         │
                     allow-listed e-mails, limits        └──read-only keys──► the users' providers
```

**Principle:** Ward keeps other people's keys, so every key must be **unable to change anything**, and Ward checks
that itself — when the key is saved and on every reading — instead of trusting what the person says it can do.

## Attacks stopped

### In the browser

| Attack | Defense | Where |
|---|---|---|
| **XSS** (a script injected in the page) | React escapes every text; `Content-Security-Policy`: scripts and calls only to Ward itself, no plugins, `base-uri` and `form-action` to Ward; pictures only from Ward, GitHub's and Google's avatar hosts | `auth/SecurityConfig` |
| **Clickjacking** (Ward in an invisible frame) | `frame-ancestors 'none'` | `SecurityConfig` |
| **CSRF** (another site acting with the person's session) | Every write needs the `X-XSRF-TOKEN` header with the `XSRF-TOKEN` cookie's value; session cookie `SameSite=Lax` | `SecurityConfig` (`csrf.spa()`), `frontend/src/api/client.ts` |
| **Stealing the session cookie** | `HttpOnly` and `Secure` (only on localhost it is not `Secure`) | `application.properties` |
| **Leaking the address in the Referer** | `Referrer-Policy: same-origin` | `SecurityConfig` |

### At the API's door

| Attack | Defense | Where |
|---|---|---|
| **Signing in without being invited** | Only GitHub or Google, only a **verified** e-mail, only one on `WARD_ALLOWED_EMAILS` (empty = nobody) | `auth/ExternalLoginService` |
| **A session that outlives the access** | On every `/api` call the account must still exist and still be allowed, or every session of it ends (401); sessions last 7 days; "Sign out everywhere" | `SessionGuard`, `SessionController` |
| **IDOR** (another person's project by its id) | Someone else's project answers 404, the same as a missing one | `project/ProjectService` |
| **Flooding the calls that reach out** (checking keys, test messages) | Per person: checking keys 10/min, listing resources 20/min, test messages 5 per 10 min, check now 5/min; 429 with the seconds to wait | `config/RateLimiter` |
| **Huge requests** | Bodies at most 256 KB; every field with `@Size` (a key at most 20,000 characters, at most 500 resources a product) | `config/BodySizeFilter`, the DTOs |
| **A forged host in the sign-in return address** | Only `X-Forwarded-Proto` and `X-Forwarded-For` (what Cloud Run sets) are believed; the visitor's `Forwarded`, `X-Forwarded-Host`… are dropped | `config/ForwardedHeadersConfig` |
| **Running the checks from outside** (`POST /internal/check`) | In production only a Google ID token for the scheduler's own account, for that address; locally a key of 32+ characters, compared in constant time | `check/SchedulerAuth` |
| **Keeping the ticks away** with "check now" | A tick that arrives during "check now" waits for it instead of being skipped | `check/CheckService` |
| **Waking Ward's database from outside** | Only liveness and readiness are public; the full health (it asks the database) needs a login | `SecurityConfig` |

### With the users' keys (Ward's own risk)

| Attack | Defense | Where |
|---|---|---|
| **A Google key that can write** | Every role of the key's account, on the project or on any resource in it, must be Cloud Asset Viewer or Browser (an allow-list); writing, IAM, making tokens, signing as another account, reading secrets or objects are forbidden permissions | `provider/google/GoogleCloudProvider` |
| **A forged Google key that sends Ward elsewhere** | `token_uri` must be Google's; the project id must have Google's format before it goes into a path | `GoogleKey` |
| **A Cloudflare token that can write or read too much** | Exactly one account; every permission on Ward's allow-list (an Edit / Write one, or a Read one Ward does not use, is refused by name); the ids Cloudflare answers go into paths only if they are ids | `provider/cloudflare/CloudflareProvider`, `CloudflareProducts.ALLOWED` |
| **A Neon user that can write** | Refused if superuser, `CREATEROLE`, `CREATEDB`, `BYPASSRLS`, `REPLICATION`, member of a role that is not read-only (even `WITH INHERIT FALSE`), or with `CREATE` / `INSERT` / `UPDATE` (also per column) / `DELETE` / `TRUNCATE` / `TRIGGER` / sequence rights; checked again on every reading | `provider/neon/NeonProvider.canWrite` |
| **A Neon string that points Ward elsewhere** (SSRF) | Only `*.neon.tech` on 5432; database and user names only letters, digits, `_` and `-`; Ward builds its own URL (`verify-full`, `readOnlyMode=always`, short timeouts) and ignores every pasted parameter | `NeonAddress` |
| **A Discord "webhook" to any address** (SSRF) | Only `https://discord.com/api/webhooks/…` (and `discordapp.com`, `ptb.`, `canary.`, `?thread_id=`) | `alert/ChannelService` |
| **A provider that answers forever or with gigabytes** | Every outgoing call: 10 s and at most 32 MB; at most 100 pages of a list | `config/HttpClients` |

### In the data

| Attack | Defense | Where |
|---|---|---|
| **Reading the keys from a stolen database** | Keys and alert targets encrypted with AES-GCM; the master key lives in Secret Manager, not in the database or the code | `crypto/Encryptor`, `CryptoConfig` |
| **Moving an encrypted key to another owner's project** | Each value is tied to its place (owner + provider, project + channel) as associated data: copied elsewhere, it does not decrypt | `Encryptor`, `Contexts` |
| **Getting a key back through the API** | Keys never come back (only the account name); the Discord webhook only by its end (`…/xyz_9`); `toString` hides keys and passwords | `ProjectService`, `ChannelService` |
| **SQL injection** | Spring Data JPA with parameters; Neon's queries are fixed SQL | repositories, `NeonProvider` |
| **Reading internals in an error** | Errors as `ProblemDetail` with a translated message, never a stack trace | `config/ErrorHandler` |

### In the infrastructure and the CI

| Attack | Defense | Where |
|---|---|---|
| **A stolen deploy key** | There is none: GitHub signs in to Google Cloud by Workload Identity Federation, trusted only for this repository (by its id and its owner's id) and only on `main` | `google-cloud/setup.sh` (`github`) |
| **The deploy account doing more than deploy** | `github-deploy` pushes images and publishes revisions of the `ward` service only; it changes no permission | `setup.sh` (`accounts`, `deploy_role`) |
| **Ward's own account reading other secrets** | `ward-run` reads only its own secrets | `setup.sh` (`accounts`) |
| **Someone in between Ward and its database** | `sslmode=verify-full` with Java's trust store | `setup.sh` (`db_url`) |
| **A vulnerable image in production** | The image updates its system packages (`apk upgrade`), so a fix arrives before the base image is rebuilt; Trivy fails the build on a critical or high vulnerability that has a fix, and the deploy publishes that very image | `Dockerfile`, `.github/workflows/ci-cd.yml` |
| **A security flaw in the code** | CodeQL analyzes the Java and the TypeScript on every push (it runs while the repository is public) | `ci-cd.yml` |
| **A changed dependency of the build** | Third-party actions pinned to a commit SHA; Docker base images pinned to a digest; the Maven wrapper checks the SHA-256 of Maven | `ci-cd.yml`, `Dockerfile`, `.mvn/wrapper/maven-wrapper.properties` |
| **A runaway bill** | At most 1 Cloud Run instance; a budget with e-mails at 50%, 90% and 100% | `setup.sh` (`deploy`, `budget`) |

## Secrets and stored data

| What | Where it lives |
|---|---|
| Database password, GitHub / Google secrets, master key, internal key, Resend key | Secret Manager in production; `backend/.env` and `backend/.env.prod` on the computer (both in `.gitignore`) |
| The users' keys, connection strings and alert targets | `project_provider.credentials` and `alert_channel.encrypted_target`, encrypted (see above) |
| Sessions | `spring_session*` in Ward's database |

## Known limits

- **CodeQL depends on the repository being public:** on a private one it needs GitHub Advanced Security (paid), so the job is skipped; Trivy still scans the image.
- **Google's key needs the `cloud-platform` scope**, because the Cloud Asset API accepts no narrower one: what keeps it
  read-only is the role allow-list, checked on every validation.
- **Neon has no read-only API key**, so Ward connects to the user's database itself; connecting wakes a sleeping
  database and spends its hours.
- **The rate limits live in memory:** they reset when Ward restarts (Ward runs on a single instance).
- **No WAF** (such as Cloud Armor) in front of Cloud Run.
- **The budget stops nothing:** it only sends e-mails, hours late; the ceiling is the single instance.
- **One shared list of who may sign in** (`WARD_ALLOWED_EMAILS`): several accounts with their own projects are phase 3.

## When changing something

- **A new route:** `/api/**` needs a login by default; read the project through its owner, so someone else's answers
  404; give a field a `@Size`; a call that reaches out to someone else gets a `RateLimiter` action.
- **A new outgoing call:** build its client with `HttpClients` (timeout and size limit).
- **A new provider:** a key that can only read, checked by an **allow-list**, on save and on every reading; ids from
  the provider are checked before they go into a path; the key encrypted with `Encryptor` and its place.
- **A new secret:** Secret Manager through `setup.sh`, never in the repository; on the computer, only in `.env`.
- **A new dependency or action:** Trivy must pass; pin an action to its SHA and a base image to its digest.
- Then update this file in the same task.
