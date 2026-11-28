# Generates google-cloud/docs/production.svg: the pieces of Ward's production and what goes between them.
# Usage (from the project root): python google-cloud/docs/generators/gen_production.py
# Written by hand from google-cloud/setup.sh and .github/workflows/ci-cd.yml: if production changes, update it and run again.
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "docs" / "generators"))
from svg import CYAN, MINT, MUTED, OK, TEXT, TITLE, VIOLET, YELLOW, Svg  # noqa: E402

W, H = 1100, 820
s = Svg(W)
s.text(40, 52, "Ward: production", 24, TITLE, "700")
s.text(40, 80, "A Google Cloud project of its own (apart from Pack's), Cloud Run in us-central1 ticked by Cloud Scheduler,", 13, MUTED)
s.text(40, 100, "the database on Neon (AWS us-east-2). Everything inside the dashed box is created by google-cloud/setup.sh.",
       13, MUTED)


def card(x, y, w, h, title, lines, color):
    s.box(x, y, w, h, color=color, opacity="0.7")
    s.text(x + 16, y + 28, title, 15, color, "700")
    for i, line in enumerate(lines):
        s.text(x + 16, y + 52 + i * 18, line, 12, TEXT if i == 0 else MUTED)


# the Google Cloud project
s.box(320, 140, 740, 410, color=MUTED, fill="none", opacity="0.6", rx=12, dashed=True)
s.label(340, 165, "GOOGLE CLOUD PROJECT · US-CENTRAL1")

card(345, 190, 210, 100, "Budget ward", ["1, on the project", "e-mails; stops nothing"], YELLOW)
card(575, 190, 210, 100, "Cloud Scheduler", ["ward-check, every 5 min", "no retry, 60 s deadline"], CYAN)
card(805, 190, 230, 100, "Secret Manager", ["db password, GitHub secret,", "master and internal keys,", "Resend and Google (optional)"], VIOLET)
card(360, 350, 300, 170, "Cloud Run: ward", ["screens + API in one container",
                                             "1 instance (state in memory)",
                                             "1 vCPU, 1 GiB, min 0",
                                             "runs the due projects per tick",
                                             "/actuator/health/liveness"], OK)
card(720, 350, 300, 100, "Artifact Registry", ["ward/ward:<commit>", "keeps the 2 most recent"], CYAN)

# outside the project
card(40, 330, 240, 90, "Browser", ["the dashboard (GitHub sign-in)", "session cookie"], TEXT)
card(40, 460, 240, 110, "Watched apps", ["GET on each component", "(e.g. Pack's site and API)", "reports: Discord"], MUTED)
card(360, 620, 300, 110, "Neon (PostgreSQL)", ["AWS us-east-2, Flyway", "sleeps when idle: writes only", "when a status changes"], MINT)
card(720, 620, 300, 110, "GitHub Actions", ["push to main, after tests + Trivy", "Workload Identity (no key)", "account github-deploy"], TEXT)

# arrows
s.path("M900 292 V322 H690 V380 H662")
s.text(760, 316, "secrets at start", 11, VIOLET)
s.line(610, 292, 610, 348)
s.text(470, 316, "POST /internal/check", 11, CYAN)
s.line(720, 420, 662, 420)
s.text(668, 438, "image", 11, CYAN)
s.line(870, 620, 870, 452)
s.text(880, 590, "docker push + deploy", 11, TEXT)
s.line(282, 375, 358, 375)
s.line(360, 500, 282, 500)
s.text(290, 492, "checks", 11, MUTED)
s.line(510, 520, 510, 618)
s.text(520, 585, "JDBC + TLS (pool of 5)", 11, MINT)

s.text(40, H - 48, "Checks: Cloud Scheduler ticks Ward every 5 min (with a Google ID token); each project runs on its own schedule", 12, MUTED)
s.text(40, H - 30, "and gets one report per run. The free quota is per billing account, shared with Pack (Scheduler: 3 free jobs).", 12, MUTED)
s.save(Path(__file__).resolve().parent.parent / "production.svg", H)
