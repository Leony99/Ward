# Generates backend/docs/erd.svg: the database tables, their columns and relations.
# Usage (from the project root): python backend/docs/generators/gen_erd.py
# Written by hand from src/main/resources/db/migration (V1__init.sql, V2__check_schedules.sql): if a migration
# changes the database,
# update the tables below and run again.
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "docs" / "generators"))
from svg import (C_STRING, CARD, CYAN, MINT, MUTED, TEXT, TITLE, VIOLET, YELLOW, Svg)  # noqa: E402

LH, HEAD, WIDTH = 22, 40, 400

# name: (x, y, color, explanation, [(column, type, mark)])   mark: PK, FK, UK or ""
TABLES = {
    "users": (40, 170, CYAN, "who uses Ward", [
        ("id", "UUID", "PK"), ("email", "VARCHAR(320)", "UK"), ("name", "VARCHAR(200)", ""),
        ("avatar_url", "VARCHAR(500)", ""), ("locale", "VARCHAR(10)", ""), ("created_at", "TIMESTAMPTZ", "")]),
    "external_login": (40, 490, CYAN, "each way to sign in (GitHub, Google)", [
        ("id", "UUID", "PK"), ("user_id", "UUID", "FK"), ("provider", "VARCHAR(20)", "UK"),
        ("external_id", "VARCHAR(100)", "UK")]),
    "project": (540, 170, MINT, "a monitored project (e.g. Pack)", [
        ("id", "UUID", "PK"), ("owner_id", "UUID", "FK"), ("name", "VARCHAR(60)", ""),
        ("description", "VARCHAR(160)", ""), ("created_at", "TIMESTAMPTZ", ""), ("updated_at", "TIMESTAMPTZ", ""),
        ("schedule_type", "VARCHAR(20)", ""), ("interval_minutes", "INT", ""), ("daily_times", "VARCHAR(40)", ""),
        ("time_zone", "VARCHAR(60)", ""), ("report_mode", "VARCHAR(20)", ""), ("position", "INT", "")]),
    "alert_channel": (540, 520, YELLOW, "where the project's report goes", [
        ("id", "UUID", "PK"), ("project_id", "UUID", "FK"), ("type", "VARCHAR(20)", "UK"),
        ("active", "BOOLEAN", ""), ("encrypted_target", "BYTEA", "")]),
    "project_provider": (1040, 170, MINT, "a provider connected to a project (a box)", [
        ("id", "UUID", "PK"), ("project_id", "UUID", "FK"), ("provider", "VARCHAR(30)", "UK"),
        ("position", "INT", ""), ("credentials", "BYTEA (encrypted)", ""), ("account", "VARCHAR(200)", ""),
        ("created_at", "TIMESTAMPTZ", "")]),
    "provider_product": (1040, 400, MINT, "a product found in the provider (a row)", [
        ("id", "UUID", "PK"), ("project_provider_id", "UUID", "FK"), ("product", "VARCHAR(60)", "UK"),
        ("name", "VARCHAR(80)", ""), ("resources", "TEXT", ""), ("position", "INT", ""),
        ("background", "BOOLEAN", ""), ("discovered_at", "TIMESTAMPTZ", "")]),
    "status_event": (1040, 640, VIOLET, "only the changes (down, back) and the first status", [
        ("id", "UUID", "PK"), ("product_id", "UUID", "FK"), ("status", "VARCHAR(20)", ""),
        ("occurred_at", "TIMESTAMPTZ", ""), ("detail_code", "VARCHAR(80)", ""), ("detail_args", "VARCHAR(300)", "")]),
    "spring_session": (40, 840, MUTED, "login sessions (Spring Session JDBC)", [
        ("primary_id", "CHAR(36)", "PK"), ("session_id", "CHAR(36)", "UK"), ("principal_name", "VARCHAR(100)", ""),
        ("creation_time · last_access_time", "BIGINT", ""), ("max_inactive_interval · expiry_time", "INT · BIGINT", "")]),
    "spring_session_attributes": (540, 840, MUTED, "the content of each session", [
        ("session_primary_id", "CHAR(36)", "PK"), ("attribute_name", "VARCHAR(200)", "PK"),
        ("attribute_bytes", "BYTEA", "")]),
}

# (child table, FK column, parent table, text)
RELATIONS = [
    ("external_login", "user_id", "users", "1 user : N logins"),
    ("project", "owner_id", "users", "1 user : N projects"),
    ("alert_channel", "project_id", "project", "1 project : up to 3 channels"),
    ("status_event", "product_id", "provider_product", "1 product : N events"),
    ("project_provider", "project_id", "project", "1 project : N providers"),
    ("provider_product", "project_provider_id", "project_provider", "1 provider : N products"),
    ("spring_session_attributes", "session_primary_id", "spring_session", "1 session : N attributes"),
]

MARK_COLOR = {"PK": YELLOW, "FK": CYAN, "UK": VIOLET}


def line_y(table, column):
    x, y, _, _, cols = TABLES[table]
    i = [c[0] for c in cols].index(column)
    return y + HEAD + 18 + i * LH - 5


def height(table):
    return HEAD + len(TABLES[table][4]) * LH + 14


W, H = 1500, 1240
s = Svg(W)
s.text(40, 52, "Ward: database tables (ERD)", 24, TITLE, "700")
s.text(40, 80, "PostgreSQL 18, created by Flyway (V1__init.sql; V2 the schedule, V3 the card order, V4 providers and products, V6 their keys, V5 drops", 13, MUTED)
s.text(40, 100, "the components). Cascading deletes: a project takes its providers, products, history and channels; a user, their logins and projects.", 13, MUTED)
s.text(40, 120, "users.locale: the screen and report language (\"en\", \"pt-BR\"; null = not chosen). project: INTERVAL every interval_minutes, or DAILY at daily_times.", 13, MUTED)
x = 40
for mark, desc in [("PK", "primary key"), ("FK", "foreign key (ON DELETE CASCADE)"), ("UK", "unique (alone or as a pair)")]:
    s.add(f'<rect x="{x}" y="138" width="28" height="18" rx="4" fill="{MARK_COLOR[mark]}" fill-opacity="0.18" stroke="{MARK_COLOR[mark]}"/>')
    s.text(x + 14, 151, mark, 10, MARK_COLOR[mark], "700", "middle")
    s.text(x + 36, 151, desc, 11, TEXT)
    x += 56 + len(desc) * 7

# relations first, so they stay behind the tables
for child, fk, parent, text in RELATIONS:
    fx, fy = TABLES[child][0], line_y(child, fk)
    px, py = TABLES[parent][0], line_y(parent, "id" if parent != "spring_session" else "primary_id")
    if fx > px:      # child to the right of the parent: leaves the parent's right edge and enters the child's left
        x1, x2 = px + WIDTH, fx
        middle = (x1 + x2) / 2
        s.path(f"M{x1} {py} H{middle} V{fy} H{x2 - 2}", CYAN, opacity="0.7")
    else:            # child below the parent: leaves on the left and goes down
        x1 = px - 14
        s.path(f"M{px} {py} H{x1} V{fy} H{fx - 2}", CYAN, opacity="0.7")

for name, (x, y, color, desc, cols) in TABLES.items():
    h = height(name)
    s.box(x, y, WIDTH, h, color, CARD, "0.7")
    s.add(f'<path d="M{x} {y + 8} a8 8 0 0 1 8 -8 h{WIDTH - 16} a8 8 0 0 1 8 8 v{HEAD - 8} h-{WIDTH} z" fill="{color}" fill-opacity="0.14"/>')
    s.text(x + 14, y + 18, name, 14, color, "700")
    s.text(x + 14, y + 33, desc, 11, MUTED)
    for i, (col, kind, mark) in enumerate(cols):
        yy = y + HEAD + 18 + i * LH
        if mark:
            c = MARK_COLOR[mark]
            s.add(f'<rect x="{x + 12}" y="{yy - 13}" width="26" height="17" rx="4" fill="{c}" fill-opacity="0.18" stroke="{c}" stroke-opacity="0.8"/>')
            s.text(x + 25, yy, mark, 10, c, "700", "middle")
        s.text(x + 46, yy, col, 12, TEXT, "700" if mark == "PK" else "400")
        s.text(x + WIDTH - 14, yy, kind, 11, C_STRING, anchor="end")

s.label(40, 820, "LOGIN SESSIONS (created in V1, used by Spring Session; Ward's code does not touch them)")
# the relations as text (they do not fit on the lines: the gap between tables is narrow)
s.text(1040, 850, "Relations (arrows: from the primary key to the foreign key):", 12, CYAN, "700")
for i, (child, fk, parent, text) in enumerate(RELATIONS):
    origin = f"{child}.{fk}" if len(child) < 20 else f"…attributes.{fk}"
    s.text(1040, 872 + i * 20, f"{text}   ({origin})", 11, TEXT)
s.text(1040, 1025, "Unique as a pair:", 12, VIOLET, "700")
for i, text in enumerate(["external_login (provider, external_id)", "alert_channel (project_id, type)",
                          "project_provider (project_id, provider)",
                          "provider_product (project_provider_id, product)"]):
    s.text(1040, 1045 + i * 18, text, 11, TEXT)
s.text(1040, 1125, "Indexes:", 12, YELLOW, "700")
for i, text in enumerate(["project (owner_id, position)", "status_event (product_id, occurred_at DESC)",
                          "project_provider (project_id, position)",
                          "provider_product (project_provider_id, position)"]):
    s.text(1040, 1145 + i * 18, text, 11, TEXT)
s.save(Path(__file__).resolve().parent.parent / "erd.svg", H)
