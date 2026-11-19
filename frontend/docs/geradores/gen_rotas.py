# Gera frontend/docs/rotas.svg: as telas do Ward, o arquivo de cada uma, o que mostram e de onde vêm os dados.
# Uso (da raiz do projeto): python frontend/docs/geradores/gen_rotas.py
# A lista abaixo é escrita à mão a partir do roteador.tsx: se uma rota mudar, atualize e rode de novo.
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "docs" / "geradores"))
from svg import AMARELO, CIANO, MENTA, MUDO, TEXTO, TITULO, VIOLETA, Svg  # noqa: E402

ROTAS = [
    dict(url="/entrar", arquivo="src/paginas/Entrar.tsx", cor=CIANO,
         mostra=["Cartão de vidro com o título \"Sua arquitetura, sempre à vista.\"",
                 "Botões \"Entrar com GitHub\" e \"Entrar com Google\" (sem e-mail e senha)",
                 "?erro=nao-autorizado: \"Esta conta não tem acesso ao Ward.\"",
                 "?erro=falha-no-login: \"Não foi possível entrar. Tente de novo.\""],
         dados=["Nenhum dado da API.",
                "Os botões são links para /oauth2/authorization/github e /google:",
                "o Spring faz o login e devolve o navegador para /; se não",
                "der certo, volta para /entrar?erro=… (FalhaNoLogin)."]),
    dict(url="/", arquivo="src/paginas/Painel.tsx", cor=MENTA,
         mostra=["Barra do topo (usuário e Sair), \"Seus projetos\" e os totais",
                 "Um CardProjeto por projeto: partes, setas, status e menu ⋯",
                 "Card \"Adicionar projeto\" e a legenda dos status",
                 "Modais: criar/editar projeto, notificações, confirmar exclusão"],
         dados=["GET /api/eu  (usuário, uma vez)",
                "GET /api/projetos  (painel, a cada 30 s)",
                "POST, PUT, DELETE /api/projetos[/{id}]  (modais de projeto)",
                "GET, PUT /api/projetos/{id}/alertas  e  POST …/{tipo}/teste",
                "Sem sessão (401): volta para /entrar."]),
]

W = 1560
s = Svg(W)
s.texto(40, 52, "Ward: rotas do frontend", 24, TITULO, "700")
s.texto(40, 80, "Duas telas, definidas em src/roteador.tsx (TanStack Router). Em produção, o Spring devolve o index.html para as duas", 13, MUDO)
s.texto(40, 100, "e o React decide qual mostrar. Toda chamada à API passa por src/api/cliente.ts (cookie de sessão + X-XSRF-TOKEN).", 13, MUDO)

y = 130
for r in ROTAS:
    h = 60 + max(len(r["mostra"]), len(r["dados"])) * 20
    s.caixa(40, y, W - 80, h, r["cor"], opacidade="0.5")
    s.add(f'<rect x="40" y="{y}" width="4" height="{h}" rx="2" fill="{r["cor"]}"/>')
    s.texto(62, y + 32, r["url"], 22, r["cor"], "700")
    s.texto(62, y + 54, r["arquivo"], 12, MUDO)
    s.rotulo(380, y + 26, "O QUE MOSTRA")
    for i, l in enumerate(r["mostra"]):
        s.texto(380, y + 50 + i * 20, "• " + l, 12, TEXTO)
    s.rotulo(1000, y + 26, "DE ONDE VÊM OS DADOS", VIOLETA)
    for i, l in enumerate(r["dados"]):
        s.texto(1000, y + 50 + i * 20, l, 12, AMARELO if l.startswith(("GET", "POST")) else TEXTO)
    y += h + 24

s.gravar(Path(__file__).resolve().parent.parent / "rotas.svg", y + 10)
