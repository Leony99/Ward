# Generates frontend/docs/folder-structure.svg: the frontend folders and what lives in each one.
# Usage (from the project root): python frontend/docs/generators/gen_folder_structure.py
# The list below is written by hand from the project: if the structure changes, update it and run again.
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "docs" / "generators"))
from svg import CYAN, MINT, VIOLET, YELLOW, tree  # noqa: E402

P, C, L, T, D = CYAN, "#79c0ff", YELLOW, MINT, VIOLET   # colors: root, code, languages, tests, docs

ITEMS = [
    (0, "frontend/", "the screens: sign-in and dashboard (React 19 + Vite + TypeScript)", P),
    (1, "index.html", "the single page; React builds everything inside #root", P),
    (1, "package.json", "dependencies and commands (dev, test, typecheck, build)", P),
    (1, "vite.config.ts", "plugins, proxy to Spring (8080) and test configuration", P),
    (1, "README.md", "how to run, how the screen talks to the API, languages, the dashboard and the look", P),
    (1, "public/favicon.svg", "Ward's logo on the browser tab", P),
    (1, "scripts/test.mjs", "runs Vitest with the right drive letter (Windows)", P),
    (1, "docs/", ".svg diagrams, their Python generators, and brand/ (the symbol and the options kept)", D),
    (1, "src/", "the code", C),
    (2, "main.tsx", "turns on React Query, Motion, the router and the languages", C),
    (2, "router.tsx", "the routes: /sign-in; in the shell, /, /how-it-works, /how-to-get-a-key", C),
    (2, "styles.css", "Tailwind, Ward's colors (@theme), glass, buttons and background", C),
    (2, "api/", "the conversation with the backend", C),
    (3, "client.ts", "every call: CSRF, Accept-Language, 401 → /sign-in, ApiError", C),
    (3, "types.ts", "the API shapes (they mirror the backend DTOs)", C),
    (3, "queries.ts", "TanStack Query queries and mutations (dashboard, projects, report, channels, language)", C),
    (2, "i18n/", "the screen languages (react-i18next)", L),
    (3, "en.json, pt-BR.json", "every screen text, in English and in Brazilian Portuguese", L),
    (3, "index.ts", "starts i18next; chooseLanguage, adoptLanguage", L),
    (3, "language.ts", "browser detection and the choice kept in localStorage", L),
    (3, "useAccountLanguage.ts", "after sign-in, puts the screen and the account on the same language", L),
    (2, "pages/", "SignIn, Dashboard (projects), HowItWorks, Providers and GetAKey", C),
    (2, "components/", "the pieces of the screens", C),
    (3, "ProjectCard, ProviderBox", "a project's card and each provider box (its colour, the products with a problem and their warnings)", C),
    (3, "SortableProjects, reorder", "dragging the cards to change their order (@dnd-kit)", C),
    (3, "StatusMark, Totals, Profile", "the status diamond, the totals, the photo and profile menu", C),
    (3, "Shell, SideMenu", "the side panel (logo, menu, PT | EN, photo; collapsible) and the page", C),
    (3, "KeyInstructions, keys.ts", "how to create each provider's key or connection (Google, Cloudflare, Neon)", C),
    (3, "ProviderTabs, tabs.ts", "one tab per provider, the same on Providers and How to get a key", C),
    (3, "ResourcePicker, resources.ts", "tick the resources a Cloudflare token reaches", C),
    (3, "LanguageSwitch", "the PT | EN switch (sign-in and side panel)", C),
    (3, "Modal, ProjectModal, …", "modals: create/edit, notifications, confirm delete", C),
    (3, "ScheduleField", "the project modal's \"Check\": every N minutes or fixed times", C),
    (3, "status.ts, useNow.ts", "pure rules (summary, details, '12 s ago', next check) and the clock", C),
    (3, "Brand, Background", "the logo and the background grid", C),
    (2, "test/", "setup.ts, data.ts (sample projects), app.tsx (the real routes)", T),
    (2, "*.test.ts(x)", "tests live next to the file they test", T),
]

tree("Ward: frontend folder structure",
     "In production, the build (dist/) goes inside Spring's jar; in development, Vite serves it on port 5173.",
     ITEMS, Path(__file__).resolve().parent.parent / "folder-structure.svg")
