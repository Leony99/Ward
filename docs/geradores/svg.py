# Peças de desenho compartilhadas pelos geradores de diagramas do Ward (backend/docs/geradores e frontend/docs/geradores).
#
# Cada gerador monta um SVG com estas funções e grava o arquivo. Para atualizar um diagrama depois de mudar o código:
#   python backend/docs/geradores/gen_fluxo.py      (e os outros gen_*.py)
#
# Estilo: editor escuro (cores de sintaxe do GitHub Dark), fonte JetBrains Mono sem ligaduras.
import re
from xml.sax.saxutils import escape

MONO = "JetBrains Mono, Fira Code, Consolas, monospace"
FUNDO, CARTAO, EDITOR, BORDA = "#0d1117", "#161b22", "#0b0f14", "#30363d"
MUDO, TEXTO, TITULO = "#8b949e", "#c9d1d9", "#e6edf3"
ERRO, OK, CIANO, VIOLETA, MENTA, AMARELO = "#f47067", "#3bca6d", "#62f0ff", "#8f76ff", "#9cffc8", "#e3b341"

# cores do código (as mesmas da legenda)
C_PALAVRA, C_ANOTACAO, C_TEXTO, C_COMENT = "#ff7b72", "#ffa657", "#a5d6ff", "#8b949e"
C_METODO, C_TIPO, C_EXCECAO, C_PADRAO = "#d2a8ff", "#79c0ff", "#f47067", "#c9d1d9"
LEGENDA_CODIGO = [("palavra-chave", C_PALAVRA), ("@anotação", C_ANOTACAO), ("Tipo / classe", C_TIPO),
                  ("método()", C_METODO), ('"texto"', C_TEXTO), ("Exceção", C_EXCECAO), ("// comentário", C_COMENT)]

PALAVRAS = {
    # Java
    "public", "private", "protected", "return", "if", "new", "int", "long", "null", "throw", "static", "final",
    "class", "boolean", "true", "false", "else", "for", "try", "catch", "void", "var", "this", "continue",
    # TypeScript / JavaScript
    "const", "let", "function", "async", "await", "export", "import", "from", "type", "interface", "undefined",
}

TOKEN = re.compile(r'(//.*$)|("(?:[^"\\]|\\.)*"|\'(?:[^\'\\]|\\.)*\'|`[^`]*`)|(@\w+)|([A-Za-z_]\w*)|(\d+)|(\s+)|(.)')


class Svg:
    """Acumula os elementos de um SVG e grava no fim."""

    def __init__(self, largura):
        self.largura = largura
        self.partes = []

    def add(self, s):
        self.partes.append(s)

    def texto(self, x, y, s, tam=12, cor=TEXTO, peso="400", ancora="start", extra=""):
        self.add(f'<text x="{x}" y="{y}" font-size="{tam}" font-weight="{peso}" fill="{cor}" '
                 f'text-anchor="{ancora}"{extra}>{escape(s)}</text>')

    def rotulo(self, x, y, s, cor=MUDO):
        """Título de seção em maiúsculas espaçadas ("O CÓDIGO, NA ORDEM")."""
        self.texto(x, y, s, 10, cor, "700", extra=' letter-spacing="2"')

    def caixa(self, x, y, w, h, cor=BORDA, fundo=CARTAO, opacidade="1", rx=8, tracejada=False):
        traco = ' stroke-dasharray="5 4"' if tracejada else ""
        self.add(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{rx}" fill="{fundo}" stroke="{cor}" '
                 f'stroke-opacity="{opacidade}"{traco}/>')

    def linha(self, x1, y1, x2, y2, cor=MUDO, seta=True, tracejada=False, opacidade="1", largura="1.5"):
        marcador = (' marker-end="url(#seta-erro)"' if cor == ERRO else ' marker-end="url(#seta)"') if seta else ""
        traco = ' stroke-dasharray="4 4"' if tracejada else ""
        self.add(f'<line x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}" stroke="{cor}" stroke-width="{largura}" '
                 f'stroke-opacity="{opacidade}"{traco}{marcador}/>')

    def caminho(self, d, cor=MUDO, seta=True, tracejada=False, opacidade="1"):
        marcador = (' marker-end="url(#seta-erro)"' if cor == ERRO else ' marker-end="url(#seta)"') if seta else ""
        traco = ' stroke-dasharray="4 4"' if tracejada else ""
        self.add(f'<path d="{d}" fill="none" stroke="{cor}" stroke-width="1.5" stroke-opacity="{opacidade}"{traco}{marcador}/>')

    def codigo_linha(self, x, y, linha, tam=12):
        self.add(f'<text x="{x}" y="{y}" font-size="{tam}" xml:space="preserve">{colorir(linha)}</text>')

    def editor(self, x, y, w, arquivo, linhas, cor):
        """Cartão de editor: cabeçalho com o arquivo e o código colorido. Devolve a altura."""
        h = altura_editor(linhas)
        self.add(f'<rect x="{x + 3}" y="{y + 3}" width="{w}" height="{h}" rx="8" fill="rgba(0,0,0,0.35)"/>')
        self.add(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="8" fill="{EDITOR}" stroke="{cor}" stroke-opacity="0.6"/>')
        self.add(f'<path d="M{x} {y + 8} a8 8 0 0 1 8 -8 h{w - 16} a8 8 0 0 1 8 8 v18 h-{w} z" fill="{cor}" fill-opacity="0.16"/>')
        self.texto(x + 14, y + 18, arquivo, 11, cor, "700")
        for i, l in enumerate(linhas):
            self.codigo_linha(x + 14, y + 48 + i * 17, l)
        return h

    def legenda_codigo(self, x, y):
        self.rotulo(x, y, "LEGENDA")
        x += 80
        for nome, cor in LEGENDA_CODIGO:
            self.add(f'<rect x="{x}" y="{y - 9}" width="10" height="10" rx="2" fill="{cor}"/>')
            self.texto(x + 16, y, nome, 11, cor)
            x += 30 + len(nome) * 7

    def gravar(self, caminho, altura):
        cabeca = [
            f'<svg xmlns="http://www.w3.org/2000/svg" width="{self.largura}" height="{altura}" viewBox="0 0 {self.largura} {altura}">',
            '<defs><style>@import url("https://fonts.googleapis.com/css2?family=JetBrains+Mono:wght@400;500;700&amp;display=swap");'
            f'text{{font-family:{MONO};font-variant-ligatures:none;font-feature-settings:"liga" 0,"calt" 0;}}</style>'
            f'<marker id="seta" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto">'
            f'<path d="M0,0 L10,5 L0,10 z" fill="{MUDO}"/></marker>'
            f'<marker id="seta-erro" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto">'
            f'<path d="M0,0 L10,5 L0,10 z" fill="{ERRO}"/></marker></defs>',
            f'<rect width="{self.largura}" height="{altura}" fill="{FUNDO}"/>',
        ]
        with open(caminho, "w", encoding="utf-8", newline="\n") as f:
            f.write("\n".join(cabeca + self.partes + ["</svg>"]) + "\n")
        print("gravado", caminho, self.largura, altura)


def arvore(titulo, subtitulo, itens, saida, largura=1300):
    """Diagrama de estrutura de pastas.

    itens: lista de (nível, nome, explicação, cor). Nível 0 é a raiz; nomes terminados em "/" são pastas.
    """
    LH, TOPO = 26, 120
    s = Svg(largura)
    s.texto(40, 52, titulo, 24, TITULO, "700")
    s.texto(40, 80, subtitulo, 13, MUDO)
    s.rotulo(40, TOPO - 18, "PASTA / ARQUIVO")
    s.rotulo(560, TOPO - 18, "O QUE TEM")
    for i, (nivel, nome, desc, cor) in enumerate(itens):
        y = TOPO + 14 + i * LH
        if i % 2 == 0:
            s.add(f'<rect x="30" y="{y - 17}" width="{largura - 60}" height="{LH}" fill="{CARTAO}" fill-opacity="0.55"/>')
        x = 44 + nivel * 26
        if nivel > 0:
            # traço da árvore: vertical do pai até aqui e horizontal até o nome
            s.add(f'<path d="M{x - 16} {y - 22} V{y - 5} H{x - 4}" fill="none" stroke="{BORDA}" stroke-width="1.2"/>')
        pasta = nome.endswith("/")
        s.texto(x, y, ("▸ " if pasta else "") + nome, 13, cor if pasta else TEXTO, "700" if pasta else "400")
        s.texto(560, y, desc, 12, MUDO if not pasta else TEXTO)
    altura = TOPO + 14 + len(itens) * LH + 30
    s.gravar(saida, altura)


def tabela(s, x, y, colunas, linhas, cores=None):
    """Tabela simples: colunas = [(titulo, largura)], linhas = [[texto, ...]]. Devolve a altura."""
    LH = 24
    xx = x
    for titulo, w in colunas:
        s.rotulo(xx + 10, y + 16, titulo)
        xx += w
    total = sum(w for _, w in colunas)
    s.add(f'<line x1="{x}" y1="{y + 26}" x2="{x + total}" y2="{y + 26}" stroke="{BORDA}"/>')
    for i, linha in enumerate(linhas):
        yy = y + 26 + (i + 1) * LH
        if i % 2 == 0:
            s.add(f'<rect x="{x}" y="{yy - 17}" width="{total}" height="{LH}" fill="{CARTAO}" fill-opacity="0.6"/>')
        xx = x
        for j, (celula, (_, w)) in enumerate(zip(linha, colunas)):
            cor = (cores[i][j] if cores and cores[i][j] else TEXTO)
            s.texto(xx + 10, yy, celula, 12, cor, "700" if j == 0 else "400")
            xx += w
    return 26 + len(linhas) * LH + 10


def altura_editor(linhas):
    return 34 + len(linhas) * 17 + 12


def colorir(linha):
    """Devolve os <tspan> de uma linha de código (Java ou TypeScript), com as cores da legenda."""
    pedacos = []
    for m in TOKEN.finditer(linha):
        coment, texto, anot, ident, num, esp, outro = m.groups()
        s = m.group(0)
        extra = ""
        if coment:
            cor, extra = C_COMENT, ' font-style="italic"'
        elif texto:
            cor = C_TEXTO
        elif anot:
            cor = C_ANOTACAO
        elif ident:
            resto = linha[m.end():]
            if ident in PALAVRAS:
                cor = C_PALAVRA
            elif ident.endswith("Exception") or ident in ("FalhaNoEnvio", "ErroApi"):
                cor = C_EXCECAO
            elif resto.startswith("(") or resto.startswith("<"):
                cor = C_METODO if not ident[0].isupper() else C_TIPO
            elif ident[0].isupper():
                cor = C_TIPO
            else:
                cor = C_PADRAO
        elif num:
            cor = C_TIPO
        else:
            cor = C_PADRAO
        pedacos.append(f'<tspan fill="{cor}"{extra}>{escape(s)}</tspan>')
    return "".join(pedacos)


def desenhar_fluxo(saida, titulo, subtitulos, pecas, rodape_pecas, etapas, erro):
    """Diagrama de fluxo do código: legenda, peças que se repetem, etapas (código + explicação) e o caminho do erro.

    pecas: [(cor, nome, linha1, linha2)]; as 3 primeiras ligadas por setas (a sequência típica).
    etapas: [dict(cor, arquivo, titulo, codigo=[...], nota=[...], erros=[(selo, texto)], chamada=str|None)]
    erro: dict(titulo, linhas=[...], codigo=[...], arquivo, saida=[...])
    """
    W, CX, CW, NX, NW, TOPO, GAP = 1500, 40, 900, 980, 480, 340, 64

    def altura_nota(e):
        return 48 + len(e["nota"]) * 17 + (len(e["erros"]) * 24 + 16 if e["erros"] else 8)

    alturas = [max(altura_editor(e["codigo"]), altura_nota(e)) for e in etapas]
    ys, y = [], TOPO
    for h in alturas:
        ys.append(y)
        y += h + GAP
    err_y = y - GAP + 50
    altura_erro = 112 + len(erro["codigo"]) * 17 + 40
    H = err_y + altura_erro + 30

    s = Svg(W)
    s.texto(40, 52, titulo, 24, TITULO, "700")
    for i, l in enumerate(subtitulos):
        s.texto(40, 80 + i * 20, l, 13, MUDO)
    s.legenda_codigo(40, 132)

    s.rotulo(40, 172, "AS PEÇAS QUE SE REPETEM")
    pw = 262
    for i, (cor, nome, l1, l2) in enumerate(pecas):
        x = 40 + i * (pw + 23)
        s.caixa(x, 184, pw, 80, cor, opacidade="0.6")
        s.texto(x + 14, 208, nome, 12, cor, "700")
        s.texto(x + 14, 230, l1, 12, TEXTO)
        s.texto(x + 14, 248, l2, 12, TEXTO)
        if i < 3:
            s.linha(x + pw + 3, 224, x + pw + 20, 224)
    for i, l in enumerate(rodape_pecas):
        s.texto(40, 290 + i * 18, l, 12, MUDO)

    s.rotulo(CX, TOPO - 14, "O CÓDIGO, NA ORDEM")
    s.rotulo(NX, TOPO - 14, "O QUE ELE FAZ")

    y_erros = []
    for i, (e, y0, h) in enumerate(zip(etapas, ys, alturas)):
        s.editor(CX, y0, CW, e["arquivo"], e["codigo"], e["cor"])
        s.caixa(NX, y0, NW, h, BORDA, CARTAO)
        s.add(f'<rect x="{NX}" y="{y0}" width="4" height="{h}" rx="2" fill="{e["cor"]}"/>')
        s.texto(NX + 18, y0 + 24, e["titulo"], 14, e["cor"], "700")
        for k, l in enumerate(e["nota"]):
            s.texto(NX + 18, y0 + 48 + k * 17, l, 12, TEXTO)
        for k, (selo, desc) in enumerate(e["erros"]):
            yy = y0 + h - 14 - (len(e["erros"]) - k) * 24 + 4
            s.add(f'<rect x="{NX + 18}" y="{yy}" width="44" height="19" rx="4" fill="{ERRO}" fill-opacity="0.16" '
                  f'stroke="{ERRO}" stroke-opacity="0.6"/>')
            s.texto(NX + 40, yy + 14, selo, 11, ERRO, "700", "middle")
            s.texto(NX + 70, yy + 14, desc, 11, TEXTO)
            s.linha(NX + NW + 2, yy + 9, W - 18, yy + 9, ERRO, seta=False, tracejada=True, opacidade="0.5")
            y_erros.append(yy + 9)
        if e["chamada"]:
            ya, yb = y0 + altura_editor(e["codigo"]) + 6, ys[i + 1] - 6
            s.linha(CX + 40, ya, CX + 40, yb)
            s.texto(CX + 54, (ya + yb) / 2 + 4, e["chamada"], 12, e["cor"] if i else MUDO, "500")

    # trilho de erro na lateral direita, até o bloco de erros
    if y_erros:
        s.linha(W - 18, min(y_erros), W - 18, err_y + 40, ERRO, seta=False, tracejada=True, opacidade="0.5")
        s.linha(W - 18, err_y + 40, W - 44, err_y + 40, ERRO, opacidade="0.7")

    s.caixa(CX, err_y, W - 130, altura_erro, ERRO, "#1c1012", "0.5")
    s.texto(CX + 20, err_y + 28, erro["titulo"], 15, ERRO, "700")
    for j, l in enumerate(erro["linhas"]):
        s.texto(CX + 20, err_y + 54 + j * 17, l, 12, TEXTO)
    y_cod = err_y + 54 + len(erro["linhas"]) * 17 + 18
    for j, l in enumerate(erro["codigo"]):
        s.codigo_linha(CX + 20, y_cod + j * 17, l)
    s.texto(CX + 880, y_cod, erro["arquivo"], 11, MUDO)
    for j, l in enumerate(erro["saida"]):
        s.texto(CX + 880, y_cod + 26 + j * 17, l, 11, C_TEXTO)
    s.gravar(saida, H)
