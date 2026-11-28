# Generates backend/docs/package-structure.svg: the Java packages, the classes of each one and who uses whom.
# Usage (from the project root): python backend/docs/generators/gen_package_structure.py
# The list below is written by hand from src/main/java/com/leonycosta/ward: if a class comes in or goes out,
# update it and run again.
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "docs" / "generators"))
from svg import (C_EXCEPTION, C_TYPE, CARD, CYAN, MINT, MUTED, TEXT, TITLE, VIOLET, YELLOW, Svg)  # noqa: E402

# package: (color, explanation, [(class, what it is)], uses)
PACKAGES = {
    "auth": (VIOLET, "sign-in and access rules", [
        ("SecurityConfig", "who accesses what; CSRF; CSP; 401 in JSON"),
        ("ExternalLoginService", "who may sign in; links GitHub and Google"),
        ("GithubUserService", "sign-in with GitHub (/user/emails)"),
        ("GoogleUserService", "sign-in with Google (email_verified)"),
        ("CurrentUser", "reads the signed-in user's id"),
        ("LoginFailureHandler", "where to go back if sign-in fails"),
        ("SessionGuard, …Config", "every /api call: still exists, still allowed"),
        ("SessionController", "POST /api/sessions/sign-out-everywhere"),
    ], ["config", "user"]),
    "user": (CYAN, "who uses Ward", [
        ("User  @Entity", "e-mail, name, picture, language"),
        ("ExternalLogin  @Entity", "(GITHUB|GOOGLE, id at the provider)"),
        ("Provider  enum", "GITHUB, GOOGLE"),
        ("UserRepository, ExternalLogin…", "queries"),
        ("MeController", "GET /api/me, PUT /api/me/locale"),
    ], ["auth", "config"]),
    "project": (MINT, "projects, their providers (boxes), products (rows), schedules", [
        ("Project, ProjectProvider  @Entity", "the project and its boxes"),
        ("ProviderProduct  @Entity", "a product found in a box (a row)"),
        ("Schedule  record", "the times, aligned to the clock, in a zone"),
        ("ScheduleType, ReportMode  enum", "INTERVAL/DAILY; CHANGES/ALWAYS"),
        ("ProjectService", "owner (404), provider keys, schedule"),
        ("ProjectController", "/api/projects, …/order, …/report-mode, …/check"),
        ("Project/ProjectProviderRepository", "queries; the cycle's list"),
        ("ProjectChanged  record", "event: tells the ticks"),
        ("dto/", "ProjectRequest, ProviderResponse, …"),
    ], ["auth", "config", "check", "provider"]),
    "check": (YELLOW, "the tick (every 5 min, from Cloud Scheduler)", [
        ("CheckService", "tick and check now: providers in parallel, 1 retry"),
        ("DueProjects, Run", "who runs: scheduled, saved, warm-up, manual"),
        ("ProductSync", "stored products = what the provider reports"),
        ("StatusRule, Outcome, Change", "down or not; what changed"),
        ("CurrentState, ProductState", "status and last runs, in memory"),
        ("MonitoredProjectCache", "monitored projects, in memory"),
        ("MonitoredProject, …Connection", "a project and its boxes"),
        ("StatusEvent, …Repository", "history: only the changes"),
        ("StatusLookup", "the status the dashboard shows"),
        ("CheckController", "POST /internal/check"),
        ("SchedulerAuth", "who may tick: Google's token (prod) or the key"),
        ("ScheduledCheck, CheckConfig", "every minute (local); the clock"),
    ], ["alert", "project", "provider"]),
    "alert": ("#ff7b72", "channels and sending the reports", [
        ("AlertChannel  @Entity, …Repository", "encrypted target"),
        ("ChannelService, ChannelController", "…/{id}/channels"),
        ("AlertService", "sends a report through every channel"),
        ("Report, ReportLine  record", "how a project's run went"),
        ("ReportPolicy, RunReason", "whether the report goes out"),
        ("AlertText", "the text, in the owner's language"),
        ("Notice  record", "title + lines + tone, for any channel"),
        ("Notifier", "interface: one per channel type"),
        ("EmailNotifier, DiscordNotifier", "Resend; webhook with embed"),
        ("ChannelType  enum", "EMAIL, DISCORD, WHATSAPP"),
        ("DeliveryFailedException", "the channel refused (502)"),
        ("dto/", "ChannelRequest, ChannelResponse"),
    ], ["auth", "config", "crypto", "project", "user", "check"]),
    "crypto": (C_TYPE, "encryption of secrets", [
        ("Encryptor", "AES-GCM, a new IV each time, tied to its place"),
        ("Contexts", "the places: owner + provider, project + channel"),
        ("ResealCiphertexts", "on start: ties older values to their place"),
        ("CryptoConfig", "reads WARD_MASTER_KEY"),
    ], []),
    "config": (MUTED, "shared pieces", [
        ("ErrorHandler", "errors → ProblemDetail, in the request language"),
        ("LocalizedException", "base: HTTP status + message key"),
        ("NotFoundException", "404"),
        ("RuleViolationException", "400"),
        ("ConflictException", "409"),
        ("TooManyRequestsException", "429"),
        ("RateLimiter", "calls per person that reach out to others"),
        ("BodySizeFilter", "request bodies at most 256 KB"),
        ("ForwardedHeadersConfig", "believes only Cloud Run's forwarded headers"),
        ("Languages", "en and pt-BR; Accept-Language → locale"),
        ("SpaController", "returns index.html (screens)"),
        ("HttpClients", "timeout and size limit of outgoing calls"),
    ], []),
    "provider": (VIOLET, "the providers a project connects to (one bean each)", [
        ("Provider  interface", "key, name, form, catalog, validate, inspect"),
        ("ConnectionForm  enum", "STATUS_PAGE, READ_ONLY_KEY, DIRECT"),
        ("Catalog  record", "what Ward watches (Providers page)"),
        ("CatalogFile", "reads catalog/*.json (the products as data)"),
        ("ProviderConnection  record", "a provider connected to a project"),
        ("Inspection, ProductReport", "found on one run; background = never red"),
        ("ProductStatus  enum", "UP, WARNING, DOWN"),
        ("StateWords", "a state's colour by its words (failed = down)"),
        ("Detail  record", "message key + arguments (translated)"),
        ("ProviderRegistry", "every Provider bean, by key"),
        ("ProviderController", "GET /api/providers, …/validate"),
        ("Validation  record", "a key's account, or its problems"),
        ("google/GoogleCloudProvider", "key, inventory: layer 2 = each state"),
        ("google/GoogleStatusPage", "layer 1: Google's incidents"),
        ("google/GoogleKey, …Products", "the key; every product, its states"),
        ("cloudflare/CloudflareProvider", "token, ticked resources: layer 2 = each state"),
        ("cloudflare/CloudflareStatusPage", "layer 1: cloudflarestatus.com"),
        ("neon/NeonProvider", "direct connection, layers 1 and 2"),
        ("neon/NeonProducts", "every neonstatus.com component; found in the db"),
        ("neon/NeonAddress", "the connection string, Neon hosts only"),
        ("neon/NeonStatusPage", "layer 1: neonstatus.com (status.io)"),
        ("neon/NeonConnector, Jdbc…", "opens the read-only connection"),
    ], []),
}

# positions: 3 columns
POS = {"auth": (40, 170), "user": (40, 380), "crypto": (40, 570), "config": (40, 690),
       "project": (540, 170), "alert": (540, 450),
       "check": (1040, 170), "provider": (1040, 740)}
WIDTH, LH, HEAD = 460, 20, 46

s = Svg(1540)
s.text(40, 52, "Ward: backend packages and classes", 24, TITLE, "700")
s.text(40, 80, "Base package com.leonycosta.ward, one package per feature. In each box, the classes and what each one does;", 13, MUTED)
s.text(40, 100, "below, the other packages it uses. Always controller → service → repository → @Entity, as in Pack.", 13, MUTED)
s.text(40, 130, "Exceptions in red; @Entity = a database table; enum and record = value types.", 12, MUTED)

heights = {}
for name, (color, desc, classes, uses) in PACKAGES.items():
    x, y = POS[name]
    h = HEAD + len(classes) * LH + (34 if uses else 14)
    heights[name] = h
    s.box(x, y, WIDTH, h, color, CARD, "0.7")
    s.add(f'<path d="M{x} {y + 8} a8 8 0 0 1 8 -8 h{WIDTH - 16} a8 8 0 0 1 8 8 v{HEAD - 12} h-{WIDTH} z" fill="{color}" fill-opacity="0.14"/>')
    s.text(x + 14, y + 20, name + "/", 15, color, "700")
    s.text(x + 14, y + 36, desc, 11, MUTED)
    for i, (cls, what) in enumerate(classes):
        yy = y + HEAD + 16 + i * LH
        class_color = C_EXCEPTION if "Exception" in cls else TEXT
        s.text(x + 14, yy, cls, 12, class_color, "700")
        s.text(x + WIDTH - 14, yy, what, 11, MUTED, anchor="end")
    if uses:
        s.text(x + 14, y + h - 12, "uses: " + ", ".join(uses), 11, CYAN)

s.save(Path(__file__).resolve().parent.parent / "package-structure.svg",
       max(POS[n][1] + heights[n] for n in PACKAGES) + 30)
