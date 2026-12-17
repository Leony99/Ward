# Ward: CI/CD

GitHub Actions, in one workflow: [ci-cd.yml](ci-cd.yml). On every push and pull request to `main` it tests both
parts, builds the image and scans it; on a push to `main` it also deploys.

| Job | What it does |
|---|---|
| `backend` | `./mvnw test` (Testcontainers uses the Docker of GitHub's machine) |
| `frontend` | `npm run typecheck`, `npm test` and `npm run build` |
| `codeql` | Security analysis of the Java and the TypeScript. Runs while the repository is public; on a private one it is skipped (it would need paid GitHub Advanced Security) |
| `docker` | Builds the image ([Dockerfile](../../Dockerfile)) and runs Trivy: fails on a critical or high vulnerability that already has a fix. On a push to `main`, hands the image over to `deploy` |
| `deploy` | Only on a push to `main`, after the jobs above: tags **the very image Trivy checked** with the commit, pushes it to Artifact Registry and swaps the image on Cloud Run (memory, limits, variables and secrets stay as [`setup.sh`](../../google-cloud/setup.sh) left them) |

## How it signs in to Google Cloud

No key is stored on GitHub: the `deploy` job uses **Workload Identity Federation**, which Google trusts only for this
repository (by its id and its owner's id) and only on `main`. It acts as the `github-deploy` account, which can push
images and publish revisions of the `ward` service, nothing else. The four repository **variables** it reads
(`GCP_PROJECT_ID`, `GCP_REGION`, `GCP_WIF_PROVIDER`, `GCP_DEPLOY_SA`) are printed by `setup.sh github`. With
`GCP_PROJECT_ID` empty the job is skipped.

## Care

- Third-party actions are pinned to their commit SHA; keep the version in a comment beside it.
- The image's base images are pinned to a digest, and the Maven wrapper checks Maven's SHA-256. The final stage runs `apk upgrade`: a pinned digest is a snapshot, and new CVEs in its Alpine packages (busybox, OpenSSL…) would fail Trivy until the base image is rebuilt and its digest bumped.
- The `frontend` job's type check (`tsc -b`) also runs inside the Docker build, which holds only `frontend/`: a test
  may not import a file outside `frontend/` (load it with `import.meta.glob`, as `keys.test.ts` does).
- What each check protects: [SECURITY.md](../../docs/SECURITY.md).
