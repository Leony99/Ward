# Gera frontend/docs/estrutura-pastas.svg: as pastas do frontend e o que fica em cada uma.
# Uso (da raiz do projeto): python frontend/docs/geradores/gen_estrutura_pastas.py
# A lista abaixo é escrita à mão a partir do projeto: se a estrutura mudar, atualize e rode de novo.
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "docs" / "geradores"))
from svg import AMARELO, CIANO, MENTA, VIOLETA, arvore  # noqa: E402

P, C, R, T, D = CIANO, "#79c0ff", AMARELO, MENTA, VIOLETA

ITENS = [
    (0, "frontend/", "as telas: login e painel (React 19 + Vite + TypeScript)", P),
    (1, "index.html", "a página única; o React monta tudo dentro do #root", P),
    (1, "package.json", "dependências e comandos (dev, test, typecheck, build)", P),
    (1, "vite.config.ts", "plugins, proxy para o Spring (8080) e configuração dos testes", P),
    (1, "README.md", "como rodar, como a tela fala com a API, o painel e o visual", P),
    (1, "public/favicon.svg", "o logo do Ward na aba do navegador", P),
    (1, "scripts/testar.mjs", "roda o Vitest com a letra do disco certa (Windows)", P),
    (1, "docs/", "diagramas .svg e os geradores Python que os criam", D),
    (1, "src/", "o código", C),
    (2, "main.tsx", "liga o React Query, o Motion e o roteador", C),
    (2, "roteador.tsx", "as rotas: /entrar e /", C),
    (2, "estilos.css", "Tailwind, cores do Ward (@theme), vidro, botões e fundo", C),
    (2, "api/", "a conversa com o backend", C),
    (3, "cliente.ts", "todas as chamadas: CSRF, 401 → /entrar, ErroApi", C),
    (3, "tipos.ts", "os formatos da API (espelham os DTOs do backend)", C),
    (3, "projetos.ts", "consultas e ações do TanStack Query (painel, projetos, canais)", C),
    (2, "paginas/", "Entrar (login) e Painel", C),
    (2, "componentes/", "as peças das telas", C),
    (3, "CardProjeto, ParteNo, Seta", "o card de um projeto, cada caixa e as ligações", C),
    (3, "MarcaStatus, Totais, BarraTopo", "o losango de status, os totais e a barra do topo", C),
    (3, "Modal, ModalProjeto, …", "modais: criar/editar, notificações, confirmar exclusão", C),
    (3, "status.ts, useAgora.ts", "regras puras (setas, resumo, 'há 12 s') e o relógio", C),
    (3, "Marca, Fundo", "o logo e a grade de fundo", C),
    (2, "teste/", "setup.ts (jest-dom) e dados.ts (projetos de exemplo)", T),
    (2, "*.test.ts(x)", "os testes ficam ao lado do arquivo que testam", T),
]

arvore("Ward: estrutura de pastas do frontend",
       "Em produção, o build (dist/) vai para dentro do jar do Spring; no desenvolvimento, o Vite serve na porta 5173.",
       ITENS, Path(__file__).resolve().parent.parent / "estrutura-pastas.svg")
