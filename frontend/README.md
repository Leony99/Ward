# Ward: frontend

As telas do Ward: o login e o painel com os cards dos projetos. É uma SPA (React + Vite). Em produção, o build vai para dentro do jar do Spring Boot, que serve as telas e a API na mesma origem.

## Sumário

- [Diagramas](#diagramas)
- [Stack](#stack)
- [Como rodar](#como-rodar)
- [Testes](#testes)
- [Estrutura](#estrutura)
- [Como a tela fala com a API](#como-a-tela-fala-com-a-api)
- [Visual](#visual)

## Stack

| Parte | Tecnologia |
|---|---|
| Base | React 19, Vite 8, TypeScript |
| Rotas | TanStack Router (`/entrar` e `/`) |
| Dados da API | TanStack Query (cache e atualização automática) |
| Estilo | Tailwind CSS 4, com as cores do Ward em `@theme` (`src/estilos.css`) |
| Animação | Motion (entrada dos cartões e troca de status) |
| Fontes | Syne (títulos) e Manrope (texto), pelo `@fontsource` |
| Testes | Vitest, Testing Library, jsdom |

## Como rodar

Precisa do backend rodando na 8080 (ver [backend/README.md](../backend/README.md)).

```bash
npm install
npm run dev          # http://localhost:5173
```

O Vite repassa para o Spring (8080) os caminhos `/api`, `/oauth2`, `/login/oauth2` e `/actuator`. Assim o navegador vê uma origem só, e o cookie de sessão e o CSRF funcionam sem CORS. O `changeOrigin: false` mantém o host `localhost:5173`, que é o endereço de retorno cadastrado no GitHub e no Google.

| Comando | O que faz |
|---|---|
| `npm run dev` | Servidor de desenvolvimento |
| `npm test` | Roda os testes uma vez |
| `npm run test:watch` | Testes em modo observação |
| `npm run typecheck` | Confere os tipos (TypeScript) |
| `npm run build` | Gera o `dist/` (que o Dockerfile coloca dentro do jar) |

## Testes

```bash
npm test
```

O `npm test` chama `scripts/testar.mjs`, e não o Vitest direto. No Windows, quando a pasta é aberta como `c:\...` (letra minúscula, como o VS Code às vezes faz), o Node carrega o Vitest duas vezes e todo teste falha com *"Vitest failed to find the current suite"*. O script inicia o Vitest a partir do caminho real (`C:\...`).

## Estrutura

```
frontend/
├── index.html
├── public/favicon.svg        o logo do Ward
├── scripts/testar.mjs        roda o Vitest com o caminho certo (ver Testes)
├── vite.config.ts            plugins, proxy para o Spring e configuração dos testes
└── src/
    ├── main.tsx              liga o React Query e o roteador
    ├── roteador.tsx          as rotas: /entrar e /
    ├── estilos.css           Tailwind, cores do Ward, vidro, botões, fundo
    ├── api/
    │   ├── cliente.ts        todas as chamadas à API (CSRF, 401, erros)
    │   └── tipos.ts          os formatos da API (espelham os DTOs do backend)
    ├── api/projetos.ts       consultas e ações (usePainel a cada 30 s, useEu, useSalvarProjeto, useExcluirProjeto,
    │                         useCanais, useSalvarCanais, useTestarCanal)
    ├── componentes/
    │   ├── CardProjeto.tsx   o card: resumo, partes ligadas por setas, menu ⋯ (Editar, Notificações, Excluir)
    │   ├── ParteNo.tsx       uma caixa do mapa (status, provedor, nome, latência ou erro)
    │   ├── Seta.tsx          a ligação entre duas partes (fluxo, quebrada ou neutra)
    │   ├── MarcaStatus.tsx   o losango de status
    │   ├── Totais.tsx        "4 no ar · 1 fora · 1 sem verificação"
    │   ├── BarraTopo.tsx     logo, usuário e "Sair"
    │   ├── status.ts         regras puras: estilo da seta, resumo do card, totais, "há 12 s"
    │   ├── useAgora.ts       a hora atual a cada segundo (para o "há 12 s" andar)
    │   ├── Modal.tsx         base dos modais (Esc, clique fora, foco preso, animação)
    │   ├── ModalProjeto.tsx  criar e editar: nome, descrição e partes (↑ ↓ ×, até 10)
    │   ├── ConfirmarExclusao.tsx  excluir só depois de digitar o nome do projeto
    │   ├── ModalNotificacoes.tsx  e-mail, Discord e WhatsApp (em breve), com "Enviar teste"
    │   ├── NotificacoesDoProjeto.tsx  busca os canais na API e abre o modal
    │   ├── Marca.tsx, Fundo.tsx
    ├── paginas/              Entrar (login), Painel
    └── teste/                setup.ts (jest-dom) e dados.ts (projetos de exemplo para os testes)
```

## Como a tela fala com a API

Tudo passa por `chamar(metodo, caminho, corpo?)` em [src/api/cliente.ts](src/api/cliente.ts):

- **Sessão:** o cookie de sessão vai sozinho (mesma origem).
- **CSRF:** em `POST`, `PUT` e `DELETE`, o valor do cookie `XSRF-TOKEN` (que o Spring entrega) volta no cabeçalho `X-XSRF-TOKEN`. Sem isso o Spring responde 403.
- **401:** a sessão acabou; a tela vai para `/entrar`.
- **Erros:** o backend responde em `ProblemDetail`; o `detail` vira a mensagem do `ErroApi`, que a tela mostra.

**Login:** os botões da tela `/entrar` são links comuns para `/oauth2/authorization/github` e `/oauth2/authorization/google`. O Spring faz o vai e volta com o provedor e devolve o navegador para `/` já logado. Se a conta não puder entrar, volta para `/entrar?erro=nao-autorizado` ("Esta conta não tem acesso ao Ward."); se a pessoa cancelar ou o provedor falhar, para `/entrar?erro=falha-no-login` ("Não foi possível entrar. Tente de novo.").

## O painel

- Um card por projeto, mais o card "Adicionar projeto". Sem projetos, aparece um convite.
- **Card:** nome, descrição e um selo com o resumo (`2 fora`, `tudo no ar`, `verificando` ou `sem verificação`). Com alguma parte fora, a borda fica vermelha.
- **Partes:** empilhadas na ordem, cada uma com o losango de status:

  | Status | Losango | À direita |
  |---|---|---|
  | `NO_AR` | menta cheio | latência e `HTTP 200` |
  | `FORA` | vermelho, pulsando | `HTTP 503` (ou o erro) e há quanto tempo |
  | `SEM_VERIFICACAO` | contorno cinza, caixa tracejada | "sem verificação" |
  | `VERIFICANDO` | contorno ciano | "verificando…" |

- **Setas:** pulso ciano descendo quando as duas partes estão no ar; tracejada em vermelho quando a de baixo está fora; cinza nos outros casos.
- **Atualização:** os dados vêm de novo a cada 30 s, e o "há 12 s" anda a cada segundo sem chamar a API.
- **Criar e editar** ("+ Novo projeto", o card "Adicionar projeto" ou "Editar" no menu ⋯): nome, descrição e as partes, cada uma com nome, provedor (texto livre, com sugestões) e endereço. Botões ↑ ↓ mudam a ordem, × remove; até 10 partes. Partes que já existiam mantêm o id. Um erro do backend (ex.: endereço bloqueado) aparece no modal, que continua aberto.
- **Excluir** ("Excluir" no menu ⋯): pede para digitar o nome do projeto antes de liberar o botão.
- Depois de salvar ou excluir, o painel é buscado de novo.
- **Notificações** ("Notificações" no menu ⋯): um interruptor por canal.
  - **E-mail:** começa com o destino atual (o da conta, se nenhum foi escolhido). Sem mudança, o destino salvo é mantido; vazio volta ao e-mail da conta.
  - **Discord:** a tela nunca recebe o webhook inteiro, só o final dele como dica (`salvo: …/abc123`). Campo vazio = manter o salvo.
  - **WhatsApp:** aparece desligado, com o selo "em breve".
  - **Enviar teste:** só nos canais já salvos como ligados (o teste usa o que está salvo); mostra "enviado ✓" ou o erro do canal.

## Visual

Baseado no projeto Tesseract (`Projects/Ideas/(Frontend)Tesseract`), conforme o rascunho aprovado em [docs/rascunho/ward-rascunho.html](../docs/rascunho/ward-rascunho.html):

| Token (Tailwind) | Cor | Uso |
|---|---|---|
| `fundo` | `#05050a` | Fundo |
| `tinta` / `suave` / `apagado` | `#ecebf3` / `#c3c0d2` / `#8b88a0` | Textos |
| `ciano` | `#62f0ff` | Destaque, foco, logo |
| `violeta` | `#8f76ff` | Degradê do título |
| `no-ar` | `#9cffc8` | Parte no ar |
| `fora` | `#ff6b81` | Parte fora |

- Cartões de vidro (`.vidro`), botões em pílula (`.botao`, `.botao-cheio`) e a grade fina de fundo (`.fundo`).
- Essas classes ficam em `@layer components`, e os estilos de base em `@layer base`. Assim, uma classe do Tailwind no elemento (ex.: `text-fora` num `.botao`) consegue mudá-las. Fora de uma camada, elas venceriam sempre.
- Sem a cena 3D do Tesseract: num painel, ela atrapalharia a leitura.
- Respeita `prefers-reduced-motion`.

## Diagramas

| Diagrama | O que mostra |
|---|---|
| [docs/estrutura-pastas.svg](docs/estrutura-pastas.svg) | As pastas do frontend e o que tem em cada uma |
| [docs/fluxo.svg](docs/fluxo.svg) | O código de "criar um projeto", do clique até o card aparecer |
| [docs/rotas.svg](docs/rotas.svg) | As telas: arquivo, o que mostram e de onde vêm os dados |

Gerados pelos scripts em [docs/geradores](docs/geradores), a partir do código. Quando o código mudar, atualize o script e rode de novo (ver [FERRAMENTAS.md](../FERRAMENTAS.md#python-só-para-os-diagramas)).
