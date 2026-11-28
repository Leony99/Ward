# Generates backend/docs/folder-structure.svg: the backend folders and what lives in each one.
# Usage (from the project root): python backend/docs/generators/gen_folder_structure.py
# The list below is written by hand from the project: if the structure changes, update it and run again.
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "docs" / "generators"))
from svg import CYAN, MINT, VIOLET, YELLOW, tree  # noqa: E402

P, J, R, T, D = CYAN, "#79c0ff", YELLOW, MINT, VIOLET   # colors: root, code, resources, tests, docs

ITEMS = [
    (0, "backend/", "API, sign-in, checks and reports (Java 21 + Spring Boot 4.1)", P),
    (1, "pom.xml", "Maven dependencies and plugins", P),
    (1, ".env.example", "template of .env (the real .env only lives on your PC)", P),
    (1, "docker-compose.yml", "the development PostgreSQL, on port 5433", P),
    (1, "README.md", "how to run, routes, packages, database and tests", P),
    (1, "docs/", ".svg diagrams and the Python generators that create them", D),
    (1, "src/main/java/com/leonycosta/ward/", "the code (one package per feature)", J),
    (2, "WardApplication.java", "Spring Boot's starting point", J),
    (2, "auth/", "GitHub and Google sign-in, who may sign in (on every call), access rules and CSP, sessions", J),
    (2, "user/", "User, ExternalLogin, GET /api/me and PUT /api/me/locale", J),
    (2, "project/", "projects, their providers and products, schedules: CRUD, owner, ProjectChanged", J),
    (2, "check/", "the tick: due projects, providers with retry, status rule, memory, who may tick", J),
    (2, "alert/", "channels per project, the report (policy, text by language) and the notifiers", J),
    (2, "crypto/", "Encryptor (AES-GCM, tied to its place) for the keys and alert targets", J),
    (2, "config/", "errors (ProblemDetail), languages, SpaController, HttpClients, limits (rate, size), forwarded headers", J),
    (1, "src/main/resources/", "configuration, texts and database", R),
    (2, "application.properties", "commented configuration; secrets come from .env or Cloud Run", R),
    (2, "application-local.properties", "local profile: cookie without https and Ward ticking itself every minute", R),
    (2, "messages.properties", "error and report texts in English (the default)", R),
    (2, "messages_pt_BR.properties", "the same texts in Brazilian Portuguese", R),
    (2, "db/migration/", "V1__init.sql (the tables) to V9__product_background.sql (Flyway)", R),
    (2, "catalog/", "google-cloud.json, cloudflare.json: the products Ward knows (data, not code)", R),
    (2, "META-INF/additional-spring-…json", "description of the ward.* properties for the editor", R),
    (2, "static/", "empty in the project; the Dockerfile puts the screens' build here", R),
    (1, "src/test/java/com/leonycosta/ward/", "tests: one file per behavior", T),
    (2, "support/", "IntegrationTest (base), ApiResponse, TestMessages, TestcontainersConfig", T),
    (2, "auth/ project/ alert/ …", "tests live in the same package as the code they test", T),
    (1, "src/test/resources/static/", "a fake index.html to test SpaController", T),
    (1, "src/test/resources/catalog/", "copies of Google's and Cloudflare's status-page names, to check the catalogs", T),
]

tree("Ward: backend folder structure",
     "Packages by feature: everything about projects lives in project/, everything about checks in check/, and so on.",
     ITEMS, Path(__file__).resolve().parent.parent / "folder-structure.svg")
