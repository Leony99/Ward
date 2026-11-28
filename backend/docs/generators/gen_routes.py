# Generates backend/docs/routes.svg: each API route, the file that defines it, what it does and where its data comes from.
# Usage (from the project root): python backend/docs/generators/gen_routes.py
# The list below is written by hand from the controllers: if a route changes, update it and run again.
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "docs" / "generators"))
from svg import CYAN, ERROR, MINT, MUTED, TEXT, TITLE, VIOLET, YELLOW, Svg, table  # noqa: E402

METHOD_COLOR = {"GET": MINT, "POST": YELLOW, "PUT": CYAN, "DELETE": ERROR}

GROUPS = [
    ("Sign-in and account", [
        ("GET", "/oauth2/authorization/{github|google}", "(Spring Security)", "Starts sign-in: sends to GitHub or Google", "no", "—"),
        ("GET", "/login/oauth2/code/{github|google}", "auth/GithubUserService, GoogleUserService", "Back from the provider: creates or links the user", "no", "users, external_login"),
        ("GET", "/api/me", "user/MeController", "Who is signed in: {id, email, name, avatarUrl, locale}", "yes", "users"),
        ("PUT", "/api/me/locale", "user/MeController", "Saves the language: {\"locale\": \"en\" | \"pt-BR\"}", "yes", "users.locale"),
        ("POST", "/api/logout", "auth/SecurityConfig (logout)", "Ends the session (204)", "yes", "spring_session"),
        ("POST", "/api/sessions/sign-out-everywhere", "auth/SessionController", "Ends every session of the person, on every device (204)", "yes", "spring_session"),
    ]),
    ("Projects and their providers", [
        ("GET", "/api/projects", "project/ProjectController", "The dashboard: projects, boxes, products and their status", "yes", "project, providers, products + memory"),
        ("POST", "/api/projects", "project/ProjectController", "Creates a project with its providers (201)", "yes", "project, project_provider"),
        ("PUT", "/api/projects/order", "project/ProjectController", "The order of the cards, after a drag (204, 400)", "yes", "project.position"),
        ("PUT", "/api/projects/{id}", "project/ProjectController", "Replaces name, description, providers, schedule", "yes", "project, project_provider"),
        ("PUT", "/api/projects/{id}/report-mode", "project/ProjectController", "When the report goes out (CHANGES or ALWAYS)", "yes", "project"),
        ("POST", "/api/projects/{id}/check", "project/ProjectController", "Check now: runs the project right away (204, 400, 409, 429)", "yes", "memory; status_event"),
        ("DELETE", "/api/projects/{id}", "project/ProjectController", "Deletes everything of the project (204)", "yes", "project (cascade)"),
    ]),
    ("Providers", [
        ("GET", "/api/providers", "provider/ProviderController", "The providers: [{key, name, connectionForm, needsCredentials, choosesResources, catalog}]", "yes", "Provider beans"),
        ("POST", "/api/providers/{key}/validate", "provider/ProviderController", "Checks a key or connection string without saving it: {account, problems, resources}", "yes", "the provider (e.g. Google)"),
    ]),
    ("Report channels", [
        ("GET", "/api/projects/{id}/channels", "alert/ChannelController", "The 3 channels, with the masked target", "yes", "alert_channel"),
        ("PUT", "/api/projects/{id}/channels", "alert/ChannelController", "Turns on, off and changes targets (encrypted)", "yes", "alert_channel"),
        ("POST", "/api/projects/{id}/channels/{type}/test", "alert/ChannelController", "Sends a test message (204, 400, 502)", "yes", "alert_channel → Resend/Discord"),
    ]),
    ("Checks and health", [
        ("POST", "/internal/check", "check/CheckController", "A tick: runs the due projects (Cloud Scheduler, 5 min)", "token", "memory; status_event"),
        ("GET", "/actuator/health/liveness", "(Spring Actuator)", "Ward is up (does not query the database)", "no", "—"),
        ("GET", "/actuator/health", "(Spring Actuator)", "The full health: asks the database, so it needs a login", "yes", "Ward's database"),
    ]),
    ("Screens", [
        ("GET", "/  and  /sign-in  (and /{route})", "config/SpaController + static/", "Returns index.html; React shows the screen", "no", "static/ (frontend build)"),
    ]),
]

COLUMNS = [("METHOD", 90), ("PATH", 380), ("FILE", 400), ("WHAT IT DOES", 440), ("LOGIN", 70), ("DATA", 260)]
W = sum(w for _, w in COLUMNS) + 80

s = Svg(W)
s.text(40, 52, "Ward: backend routes", 24, TITLE, "700")
s.text(40, 80, "Login: \"yes\" = session (without it, 401 in JSON) and writes with the X-XSRF-TOKEN header; \"key\" = X-Ward-Key header.", 13, MUTED)
s.text(40, 100, "Errors always as ProblemDetail ({status, title, detail}), with the detail in the Accept-Language language (en or pt-BR).", 13, MUTED)
s.text(40, 120, "Someone else's project answers 404, the same as one that does not exist.", 13, MUTED)
y = 156
for name, routes in GROUPS:
    s.text(40, y, name, 15, VIOLET, "700")
    rows = [list(r) for r in routes]
    colors = [[METHOD_COLOR[r[0]], TEXT, MUTED, None, None, MUTED] for r in routes]
    y += 10 + table(s, 40, y + 6, COLUMNS, rows, colors) + 24
s.save(Path(__file__).resolve().parent.parent / "routes.svg", y + 10)
