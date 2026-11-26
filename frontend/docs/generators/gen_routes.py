# Generates frontend/docs/routes.svg: Ward's screens, the file of each one, what they show and where the data comes from.
# Usage (from the project root): python frontend/docs/generators/gen_routes.py
# The list below is written by hand from router.tsx: if a route changes, update it and run again.
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "docs" / "generators"))
from svg import CYAN, MINT, MUTED, TEXT, TITLE, VIOLET, YELLOW, Svg  # noqa: E402

ROUTES = [
    dict(url="/sign-in", file="src/pages/SignIn.tsx", color=CYAN,
         shows=["Glass card titled \"Your architecture, always in sight.\"",
                "\"Sign in with GitHub\" and \"Sign in with Google\" (no e-mail and password)",
                "PT | EN switch: the choice is kept for after sign-in",
                "?error=unauthorized: \"This account does not have access to Ward.\"",
                "?error=login-failed: \"Could not sign in. Try again.\""],
         data=["No API data.",
               "The buttons are links to /oauth2/authorization/github and /google:",
               "Spring signs in and sends the browser back to /; if it fails,",
               "it comes back to /sign-in?error=… (LoginFailureHandler)."]),
    dict(url="/", file="src/pages/Dashboard.tsx", color=MINT,
         shows=["Top bar (PT | EN, user and Sign out), \"Your projects\" and the totals",
                "One ProjectCard per project: provider boxes, product rows, next check, ⋯ menu",
                "\"Add project\" card and the status legend",
                "Modals: project (with the schedule), notifications, delete"],
         data=["GET /api/me  (user and saved language, once)",
               "PUT /api/me/locale  (language: chosen or detected)",
               "GET /api/projects  (dashboard, every 30 s)",
               "POST, PUT, DELETE /api/projects[/{id}]  (project modals)",
               "GET /api/providers  (the \"+ Provider\" list, once)",
               "PUT /api/projects/order  (dragging the cards)",
               "POST /api/projects/{id}/check  (the card's ↻ button)",
               "PUT /api/projects/{id}/report-mode  (notifications modal)",
               "GET, PUT /api/projects/{id}/channels  and  POST …/{type}/test",
               "No session (401): back to /sign-in."]),
]

W = 1560
s = Svg(W)
s.text(40, 52, "Ward: frontend routes", 24, TITLE, "700")
s.text(40, 80, "Two screens, defined in src/router.tsx (TanStack Router). In production, Spring returns index.html for both and React", 13, MUTED)
s.text(40, 100, "decides which one to show. Every API call goes through src/api/client.ts (session cookie + X-XSRF-TOKEN + Accept-Language).", 13, MUTED)
s.text(40, 120, "Every text comes from src/i18n/en.json or pt-BR.json: the browser language decides first, then the PT | EN switch.", 13, MUTED)

y = 150
for r in ROUTES:
    h = 60 + max(len(r["shows"]), len(r["data"])) * 20
    s.box(40, y, W - 80, h, r["color"], opacity="0.5")
    s.add(f'<rect x="40" y="{y}" width="4" height="{h}" rx="2" fill="{r["color"]}"/>')
    s.text(62, y + 32, r["url"], 22, r["color"], "700")
    s.text(62, y + 54, r["file"], 12, MUTED)
    s.label(380, y + 26, "WHAT IT SHOWS")
    for i, l in enumerate(r["shows"]):
        s.text(380, y + 50 + i * 20, "• " + l, 12, TEXT)
    s.label(1000, y + 26, "WHERE THE DATA COMES FROM", VIOLET)
    for i, l in enumerate(r["data"]):
        s.text(1000, y + 50 + i * 20, l, 12, YELLOW if l.startswith(("GET", "POST", "PUT")) else TEXT)
    y += h + 24

s.save(Path(__file__).resolve().parent.parent / "routes.svg", y + 10)
