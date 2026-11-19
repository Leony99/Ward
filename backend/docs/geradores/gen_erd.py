# Gera backend/docs/erd.svg: as tabelas do banco, as colunas e as relações.
# Uso (da raiz do projeto): python backend/docs/geradores/gen_erd.py
# Escrito à mão a partir de src/main/resources/db/migration/V1__inicial.sql: se uma migração mudar o banco,
# atualize as tabelas abaixo e rode de novo.
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "docs" / "geradores"))
from svg import (AMARELO, BORDA, C_TEXTO, CARTAO, CIANO, MENTA, MUDO, TEXTO, TITULO, VIOLETA, Svg)  # noqa: E402

LH, CAB, LARG = 22, 40, 400

# nome: (x, y, cor, explicação, [(coluna, tipo, marca)])   marca: PK, FK, UK ou ""
TABELAS = {
    "usuario": (40, 150, CIANO, "quem usa o Ward", [
        ("id", "UUID", "PK"), ("email", "VARCHAR(320)", "UK"), ("nome", "VARCHAR(200)", ""),
        ("avatar_url", "VARCHAR(500)", ""), ("criado_em", "TIMESTAMPTZ", "")]),
    "login_externo": (40, 470, CIANO, "cada forma de entrar (GitHub, Google)", [
        ("id", "UUID", "PK"), ("usuario_id", "UUID", "FK"), ("provedor", "VARCHAR(20)", "UK"),
        ("id_externo", "VARCHAR(100)", "UK")]),
    "projeto": (540, 150, MENTA, "um projeto vigiado (ex.: Pack)", [
        ("id", "UUID", "PK"), ("usuario_id", "UUID", "FK"), ("nome", "VARCHAR(60)", ""),
        ("descricao", "VARCHAR(160)", ""), ("criado_em", "TIMESTAMPTZ", ""), ("atualizado_em", "TIMESTAMPTZ", "")]),
    "canal_alerta": (540, 470, AMARELO, "por onde o projeto avisa", [
        ("id", "UUID", "PK"), ("projeto_id", "UUID", "FK"), ("tipo", "VARCHAR(20)", "UK"),
        ("ativo", "BOOLEAN", ""), ("destino_cifrado", "BYTEA", "")]),
    "parte": (1040, 150, MENTA, "uma caixa do mapa", [
        ("id", "UUID", "PK"), ("projeto_id", "UUID", "FK"), ("nome", "VARCHAR(60)", ""),
        ("provedor_rotulo", "VARCHAR(60)", ""), ("url", "VARCHAR(500)", ""), ("posicao", "INT", "")]),
    "evento_status": (1040, 470, VIOLETA, "só as mudanças (caiu, voltou)", [
        ("id", "UUID", "PK"), ("parte_id", "UUID", "FK"), ("url", "VARCHAR(500)", ""),
        ("status", "VARCHAR(20)", ""), ("ocorrido_em", "TIMESTAMPTZ", ""), ("codigo_http", "INT", ""),
        ("erro", "VARCHAR(300)", ""), ("latencia_ms", "BIGINT", "")]),
    "spring_session": (40, 820, MUDO, "sessões de login (Spring Session JDBC)", [
        ("primary_id", "CHAR(36)", "PK"), ("session_id", "CHAR(36)", "UK"), ("principal_name", "VARCHAR(100)", ""),
        ("creation_time · last_access_time", "BIGINT", ""), ("max_inactive_interval · expiry_time", "INT · BIGINT", "")]),
    "spring_session_attributes": (540, 820, MUDO, "o conteúdo de cada sessão", [
        ("session_primary_id", "CHAR(36)", "PK"), ("attribute_name", "VARCHAR(200)", "PK"),
        ("attribute_bytes", "BYTEA", "")]),
}

# (tabela filha, coluna FK, tabela mãe, texto)
RELACOES = [
    ("login_externo", "usuario_id", "usuario", "1 usuário : N logins"),
    ("projeto", "usuario_id", "usuario", "1 usuário : N projetos"),
    ("parte", "projeto_id", "projeto", "1 projeto : N partes"),
    ("canal_alerta", "projeto_id", "projeto", "1 projeto : até 3 canais"),
    ("evento_status", "parte_id", "parte", "1 parte : N eventos"),
    ("spring_session_attributes", "session_primary_id", "spring_session", "1 sessão : N atributos"),
]

MARCA_COR = {"PK": AMARELO, "FK": CIANO, "UK": VIOLETA}


def linha_y(tabela, coluna):
    x, y, _, _, cols = TABELAS[tabela]
    i = [c[0] for c in cols].index(coluna)
    return y + CAB + 18 + i * LH - 5


def altura(tabela):
    return CAB + len(TABELAS[tabela][4]) * LH + 14


W, H = 1500, 1090
s = Svg(W)
s.texto(40, 52, "Ward: tabelas do banco (ERD)", 24, TITULO, "700")
s.texto(40, 80, "PostgreSQL 18, criado pelo Flyway (V1__inicial.sql). Exclusões em cascata: excluir um projeto apaga as partes,", 13, MUDO)
s.texto(40, 100, "o histórico (evento_status) e os canais; excluir um usuário apaga os logins e os projetos dele.", 13, MUDO)
x = 40
for marca, desc in [("PK", "chave primária"), ("FK", "chave estrangeira (ON DELETE CASCADE)"), ("UK", "única (sozinha ou em par)")]:
    s.add(f'<rect x="{x}" y="118" width="28" height="18" rx="4" fill="{MARCA_COR[marca]}" fill-opacity="0.18" stroke="{MARCA_COR[marca]}"/>')
    s.texto(x + 14, 131, marca, 10, MARCA_COR[marca], "700", "middle")
    s.texto(x + 36, 131, desc, 11, TEXTO)
    x += 56 + len(desc) * 7

# relações primeiro, para ficarem atrás das tabelas
for filha, fk, mae, texto in RELACOES:
    fx, fy = TABELAS[filha][0], linha_y(filha, fk)
    mx, my = TABELAS[mae][0], linha_y(mae, "id" if mae != "spring_session" else "primary_id")
    if fx > mx:      # filha à direita da mãe: sai da borda direita da mãe e entra pela esquerda da filha
        x1, x2 = mx + LARG, fx
        meio = (x1 + x2) / 2
        s.caminho(f"M{x1} {my} H{meio} V{fy} H{x2 - 2}", CIANO, opacidade="0.7")
    else:            # filha embaixo da mãe: sai pela esquerda e desce
        x1 = mx - 14
        s.caminho(f"M{mx} {my} H{x1} V{fy} H{fx - 2}", CIANO, opacidade="0.7")

for nome, (x, y, cor, desc, cols) in TABELAS.items():
    h = altura(nome)
    s.caixa(x, y, LARG, h, cor, CARTAO, "0.7")
    s.add(f'<path d="M{x} {y + 8} a8 8 0 0 1 8 -8 h{LARG - 16} a8 8 0 0 1 8 8 v{CAB - 8} h-{LARG} z" fill="{cor}" fill-opacity="0.14"/>')
    s.texto(x + 14, y + 18, nome, 14, cor, "700")
    s.texto(x + 14, y + 33, desc, 11, MUDO)
    for i, (col, tipo, marca) in enumerate(cols):
        yy = y + CAB + 18 + i * LH
        if marca:
            c = MARCA_COR[marca]
            s.add(f'<rect x="{x + 12}" y="{yy - 13}" width="26" height="17" rx="4" fill="{c}" fill-opacity="0.18" stroke="{c}" stroke-opacity="0.8"/>')
            s.texto(x + 25, yy, marca, 10, c, "700", "middle")
        s.texto(x + 46, yy, col, 12, TEXTO, "700" if marca == "PK" else "400")
        s.texto(x + LARG - 14, yy, tipo, 11, C_TEXTO, ancora="end")

s.rotulo(40, 800, "SESSÕES DE LOGIN (criadas no V1, usadas pelo Spring Session; o código do Ward não mexe nelas)")
# as relações em texto (nas linhas não cabem: o vão entre as tabelas é estreito)
s.texto(1040, 740, "Relações (setas: da chave primária para a estrangeira):", 12, CIANO, "700")
for i, (filha, fk, mae, texto) in enumerate(RELACOES):
    origem = f"{filha}.{fk}" if len(filha) < 20 else f"…attributes.{fk}"
    s.texto(1040, 762 + i * 20, f"{texto}   ({origem})", 11, TEXTO)
s.texto(1040, 900, "Únicas em par:", 12, VIOLETA, "700")
s.texto(1040, 922, "login_externo (provedor, id_externo)", 12, TEXTO)
s.texto(1040, 944, "canal_alerta (projeto_id, tipo)", 12, TEXTO)
s.texto(1040, 980, "Índices:", 12, AMARELO, "700")
s.texto(1040, 1002, "projeto (usuario_id, criado_em)", 12, TEXTO)
s.texto(1040, 1024, "parte (projeto_id, posicao)", 12, TEXTO)
s.texto(1040, 1046, "evento_status (parte_id, ocorrido_em DESC)", 12, TEXTO)
s.gravar(Path(__file__).resolve().parent.parent / "erd.svg", H)
