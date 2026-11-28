# Drawing pieces of Ward's diagram generators. The same file sits next to the generators of each part
# (backend/docs/generators, frontend/docs/generators, google-cloud/docs/generators): a change goes to all three.
#
# Each generator builds an SVG with these functions and writes the file. To update a diagram after changing the code:
#   python backend/docs/generators/gen_flow.py      (and the other gen_*.py)
#
# Style: dark editor (GitHub Dark syntax colors), JetBrains Mono font without ligatures.
import re
from xml.sax.saxutils import escape

MONO = "JetBrains Mono, Fira Code, Consolas, monospace"
BG, CARD, EDITOR, BORDER = "#0d1117", "#161b22", "#0b0f14", "#30363d"
MUTED, TEXT, TITLE = "#8b949e", "#c9d1d9", "#e6edf3"
ERROR, OK, CYAN, VIOLET, MINT, YELLOW = "#f47067", "#3bca6d", "#62f0ff", "#8f76ff", "#9cffc8", "#e3b341"

# code colors (the same as the legend)
C_KEYWORD, C_ANNOTATION, C_STRING, C_COMMENT = "#ff7b72", "#ffa657", "#a5d6ff", "#8b949e"
C_METHOD, C_TYPE, C_EXCEPTION, C_DEFAULT = "#d2a8ff", "#79c0ff", "#f47067", "#c9d1d9"
CODE_LEGEND = [("keyword", C_KEYWORD), ("@annotation", C_ANNOTATION), ("Type / class", C_TYPE),
               ("method()", C_METHOD), ('"string"', C_STRING), ("Exception", C_EXCEPTION), ("// comment", C_COMMENT)]

KEYWORDS = {
    # Java
    "public", "private", "protected", "return", "if", "new", "int", "long", "null", "throw", "static", "final",
    "class", "boolean", "true", "false", "else", "for", "try", "catch", "void", "var", "this", "continue",
    # TypeScript / JavaScript
    "const", "let", "function", "async", "await", "export", "import", "from", "type", "interface", "undefined",
}

TOKEN = re.compile(r'(//.*$)|("(?:[^"\\]|\\.)*"|\'(?:[^\'\\]|\\.)*\'|`[^`]*`)|(@\w+)|([A-Za-z_]\w*)|(\d+)|(\s+)|(.)')


class Svg:
    """Collects the elements of an SVG and writes them at the end."""

    def __init__(self, width):
        self.width = width
        self.parts = []

    def add(self, s):
        self.parts.append(s)

    def text(self, x, y, s, size=12, color=TEXT, weight="400", anchor="start", extra=""):
        self.add(f'<text x="{x}" y="{y}" font-size="{size}" font-weight="{weight}" fill="{color}" '
                 f'text-anchor="{anchor}"{extra}>{escape(s)}</text>')

    def label(self, x, y, s, color=MUTED):
        """Section title in spaced capitals ("THE CODE, IN ORDER")."""
        self.text(x, y, s, 10, color, "700", extra=' letter-spacing="2"')

    def box(self, x, y, w, h, color=BORDER, fill=CARD, opacity="1", rx=8, dashed=False):
        dash = ' stroke-dasharray="5 4"' if dashed else ""
        self.add(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{rx}" fill="{fill}" stroke="{color}" '
                 f'stroke-opacity="{opacity}"{dash}/>')

    def line(self, x1, y1, x2, y2, color=MUTED, arrow=True, dashed=False, opacity="1", width="1.5"):
        marker = (' marker-end="url(#arrow-error)"' if color == ERROR else ' marker-end="url(#arrow)"') if arrow else ""
        dash = ' stroke-dasharray="4 4"' if dashed else ""
        self.add(f'<line x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}" stroke="{color}" stroke-width="{width}" '
                 f'stroke-opacity="{opacity}"{dash}{marker}/>')

    def path(self, d, color=MUTED, arrow=True, dashed=False, opacity="1"):
        marker = (' marker-end="url(#arrow-error)"' if color == ERROR else ' marker-end="url(#arrow)"') if arrow else ""
        dash = ' stroke-dasharray="4 4"' if dashed else ""
        self.add(f'<path d="{d}" fill="none" stroke="{color}" stroke-width="1.5" stroke-opacity="{opacity}"{dash}{marker}/>')

    def code_line(self, x, y, line, size=12):
        self.add(f'<text x="{x}" y="{y}" font-size="{size}" xml:space="preserve">{colorize(line)}</text>')

    def editor(self, x, y, w, file, lines, color):
        """Editor card: a header with the file and the colored code. Returns the height."""
        h = editor_height(lines)
        self.add(f'<rect x="{x + 3}" y="{y + 3}" width="{w}" height="{h}" rx="8" fill="rgba(0,0,0,0.35)"/>')
        self.add(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="8" fill="{EDITOR}" stroke="{color}" stroke-opacity="0.6"/>')
        self.add(f'<path d="M{x} {y + 8} a8 8 0 0 1 8 -8 h{w - 16} a8 8 0 0 1 8 8 v18 h-{w} z" fill="{color}" fill-opacity="0.16"/>')
        self.text(x + 14, y + 18, file, 11, color, "700")
        for i, l in enumerate(lines):
            self.code_line(x + 14, y + 48 + i * 17, l)
        return h

    def code_legend(self, x, y):
        self.label(x, y, "LEGEND")
        x += 80
        for name, color in CODE_LEGEND:
            self.add(f'<rect x="{x}" y="{y - 9}" width="10" height="10" rx="2" fill="{color}"/>')
            self.text(x + 16, y, name, 11, color)
            x += 30 + len(name) * 7

    def save(self, path, height):
        head = [
            f'<svg xmlns="http://www.w3.org/2000/svg" width="{self.width}" height="{height}" viewBox="0 0 {self.width} {height}">',
            '<defs><style>@import url("https://fonts.googleapis.com/css2?family=JetBrains+Mono:wght@400;500;700&amp;display=swap");'
            f'text{{font-family:{MONO};font-variant-ligatures:none;font-feature-settings:"liga" 0,"calt" 0;}}</style>'
            f'<marker id="arrow" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto">'
            f'<path d="M0,0 L10,5 L0,10 z" fill="{MUTED}"/></marker>'
            f'<marker id="arrow-error" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto">'
            f'<path d="M0,0 L10,5 L0,10 z" fill="{ERROR}"/></marker></defs>',
            f'<rect width="{self.width}" height="{height}" fill="{BG}"/>',
        ]
        with open(path, "w", encoding="utf-8", newline="\n") as f:
            f.write("\n".join(head + self.parts + ["</svg>"]) + "\n")
        print("written", path, self.width, height)


def tree(title, subtitle, items, output, width=1300):
    """Folder structure diagram.

    items: list of (level, name, explanation, color). Level 0 is the root; names ending in "/" are folders.
    """
    LH, TOP = 26, 120
    s = Svg(width)
    s.text(40, 52, title, 24, TITLE, "700")
    s.text(40, 80, subtitle, 13, MUTED)
    s.label(40, TOP - 18, "FOLDER / FILE")
    s.label(560, TOP - 18, "WHAT IT HOLDS")
    for i, (level, name, desc, color) in enumerate(items):
        y = TOP + 14 + i * LH
        if i % 2 == 0:
            s.add(f'<rect x="30" y="{y - 17}" width="{width - 60}" height="{LH}" fill="{CARD}" fill-opacity="0.55"/>')
        x = 44 + level * 26
        if level > 0:
            # tree line: vertical from the parent down to here and horizontal up to the name
            s.add(f'<path d="M{x - 16} {y - 22} V{y - 5} H{x - 4}" fill="none" stroke="{BORDER}" stroke-width="1.2"/>')
        folder = name.endswith("/")
        s.text(x, y, ("▸ " if folder else "") + name, 13, color if folder else TEXT, "700" if folder else "400")
        s.text(560, y, desc, 12, MUTED if not folder else TEXT)
    height = TOP + 14 + len(items) * LH + 30
    s.save(output, height)


def table(s, x, y, columns, rows, colors=None):
    """Simple table: columns = [(title, width)], rows = [[text, ...]]. Returns the height."""
    LH = 24
    xx = x
    for title, w in columns:
        s.label(xx + 10, y + 16, title)
        xx += w
    total = sum(w for _, w in columns)
    s.add(f'<line x1="{x}" y1="{y + 26}" x2="{x + total}" y2="{y + 26}" stroke="{BORDER}"/>')
    for i, row in enumerate(rows):
        yy = y + 26 + (i + 1) * LH
        if i % 2 == 0:
            s.add(f'<rect x="{x}" y="{yy - 17}" width="{total}" height="{LH}" fill="{CARD}" fill-opacity="0.6"/>')
        xx = x
        for j, (cell, (_, w)) in enumerate(zip(row, columns)):
            color = (colors[i][j] if colors and colors[i][j] else TEXT)
            s.text(xx + 10, yy, cell, 12, color, "700" if j == 0 else "400")
            xx += w
    return 26 + len(rows) * LH + 10


def editor_height(lines):
    return 34 + len(lines) * 17 + 12


def colorize(line):
    """Returns the <tspan>s of a line of code (Java or TypeScript), with the legend colors."""
    pieces = []
    for m in TOKEN.finditer(line):
        comment, string, annotation, ident, num, space, other = m.groups()
        s = m.group(0)
        extra = ""
        if comment:
            color, extra = C_COMMENT, ' font-style="italic"'
        elif string:
            color = C_STRING
        elif annotation:
            color = C_ANNOTATION
        elif ident:
            rest = line[m.end():]
            if ident in KEYWORDS:
                color = C_KEYWORD
            elif ident.endswith("Exception") or ident == "ApiError":
                color = C_EXCEPTION
            elif rest.startswith("(") or rest.startswith("<"):
                color = C_METHOD if not ident[0].isupper() else C_TYPE
            elif ident[0].isupper():
                color = C_TYPE
            else:
                color = C_DEFAULT
        elif num:
            color = C_TYPE
        else:
            color = C_DEFAULT
        pieces.append(f'<tspan fill="{color}"{extra}>{escape(s)}</tspan>')
    return "".join(pieces)


def draw_flow(output, title, subtitles, pieces, pieces_footer, steps, error):
    """Code flow diagram: legend, the recurring pieces, the steps (code + explanation) and the error path.

    pieces: [(color, name, line1, line2)]; the first 3 linked by arrows (the typical sequence).
    steps: [dict(color, file, title, code=[...], note=[...], errors=[(badge, text)], call=str|None)]
    error: dict(title, lines=[...], code=[...], file, output=[...])
    """
    W, CX, CW, NX, NW, TOP, GAP = 1500, 40, 900, 980, 480, 340, 64

    def note_height(e):
        return 48 + len(e["note"]) * 17 + (len(e["errors"]) * 24 + 16 if e["errors"] else 8)

    heights = [max(editor_height(e["code"]), note_height(e)) for e in steps]
    ys, y = [], TOP
    for h in heights:
        ys.append(y)
        y += h + GAP
    err_y = y - GAP + 50
    error_height = 112 + len(error["code"]) * 17 + 40
    H = err_y + error_height + 30

    s = Svg(W)
    s.text(40, 52, title, 24, TITLE, "700")
    for i, l in enumerate(subtitles):
        s.text(40, 80 + i * 20, l, 13, MUTED)
    s.code_legend(40, 132)

    s.label(40, 172, "THE RECURRING PIECES")
    pw = 262
    for i, (color, name, l1, l2) in enumerate(pieces):
        x = 40 + i * (pw + 23)
        s.box(x, 184, pw, 80, color, opacity="0.6")
        s.text(x + 14, 208, name, 12, color, "700")
        s.text(x + 14, 230, l1, 12, TEXT)
        s.text(x + 14, 248, l2, 12, TEXT)
        if i < 3:
            s.line(x + pw + 3, 224, x + pw + 20, 224)
    for i, l in enumerate(pieces_footer):
        s.text(40, 290 + i * 18, l, 12, MUTED)

    s.label(CX, TOP - 14, "THE CODE, IN ORDER")
    s.label(NX, TOP - 14, "WHAT IT DOES")

    y_errors = []
    for i, (e, y0, h) in enumerate(zip(steps, ys, heights)):
        s.editor(CX, y0, CW, e["file"], e["code"], e["color"])
        s.box(NX, y0, NW, h, BORDER, CARD)
        s.add(f'<rect x="{NX}" y="{y0}" width="4" height="{h}" rx="2" fill="{e["color"]}"/>')
        s.text(NX + 18, y0 + 24, e["title"], 14, e["color"], "700")
        for k, l in enumerate(e["note"]):
            s.text(NX + 18, y0 + 48 + k * 17, l, 12, TEXT)
        for k, (badge, desc) in enumerate(e["errors"]):
            yy = y0 + h - 14 - (len(e["errors"]) - k) * 24 + 4
            s.add(f'<rect x="{NX + 18}" y="{yy}" width="44" height="19" rx="4" fill="{ERROR}" fill-opacity="0.16" '
                  f'stroke="{ERROR}" stroke-opacity="0.6"/>')
            s.text(NX + 40, yy + 14, badge, 11, ERROR, "700", "middle")
            s.text(NX + 70, yy + 14, desc, 11, TEXT)
            s.line(NX + NW + 2, yy + 9, W - 18, yy + 9, ERROR, arrow=False, dashed=True, opacity="0.5")
            y_errors.append(yy + 9)
        if e["call"]:
            ya, yb = y0 + editor_height(e["code"]) + 6, ys[i + 1] - 6
            s.line(CX + 40, ya, CX + 40, yb)
            s.text(CX + 54, (ya + yb) / 2 + 4, e["call"], 12, e["color"] if i else MUTED, "500")

    # error rail on the right side, down to the error block
    if y_errors:
        s.line(W - 18, min(y_errors), W - 18, err_y + 40, ERROR, arrow=False, dashed=True, opacity="0.5")
        s.line(W - 18, err_y + 40, W - 44, err_y + 40, ERROR, opacity="0.7")

    s.box(CX, err_y, W - 130, error_height, ERROR, "#1c1012", "0.5")
    s.text(CX + 20, err_y + 28, error["title"], 15, ERROR, "700")
    for j, l in enumerate(error["lines"]):
        s.text(CX + 20, err_y + 54 + j * 17, l, 12, TEXT)
    y_code = err_y + 54 + len(error["lines"]) * 17 + 18
    for j, l in enumerate(error["code"]):
        s.code_line(CX + 20, y_code + j * 17, l)
    s.text(CX + 880, y_code, error["file"], 11, MUTED)
    for j, l in enumerate(error["output"]):
        s.text(CX + 880, y_code + 26 + j * 17, l, 11, C_STRING)
    s.save(output, H)
