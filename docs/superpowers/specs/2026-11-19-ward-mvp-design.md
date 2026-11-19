# Ward — design do MVP

Data: 2026-11-19. Status: **aprovado por Leony em 2026-11-19**.

## Sumário

- [Intenção](#intenção)
- [Objetivos, fora do escopo e o que seria fracasso](#objetivos-fora-do-escopo-e-o-que-seria-fracasso)
- [Restrições](#restrições)
- [Abordagens consideradas](#abordagens-consideradas)
- [O que o usuário vê](#o-que-o-usuário-vê)
- [Arquitetura](#arquitetura)
- [Backend](#backend)
- [Frontend](#frontend)
- [Verificação e status](#verificação-e-status)
- [Alertas](#alertas)
- [Segurança](#segurança)
- [Testes](#testes)
- [Documentação do projeto](#documentação-do-projeto)
- [Decisões tomadas pelo Claude](#decisões-tomadas-pelo-claude)
- [Deixado para quem constrói](#deixado-para-quem-constrói)

## Intenção

O Ward vigia aplicações. A pessoa entra com GitHub ou Google, vê os seus projetos em cards e, dentro de cada card, as partes da arquitetura (ex.: Cloudflare → Cloud Run → Neon), ligadas por setas, cada uma com o seu status. Quando uma parte cai, o Ward avisa pelos canais escolhidos para aquele projeto.

**Por quê:**

- Leony quer usar o Ward em todos os projetos dele, começando pelo Pack.
- É uma peça de portfólio para vagas de backend Java júnior.
- Se der certo, pode virar SaaS.

O diferencial frente a UptimeRobot e outros é mostrar a **arquitetura**, e não só "está no ar?". O MVP é básico: ele monta a base, e as integrações com os provedores vêm na fase 2.

## Objetivos, fora do escopo e o que seria fracasso

**Objetivos do MVP:**

1. Login com **GitHub** e **Google**. Não há e-mail e senha.
2. Painel com um card por projeto, como no rascunho aprovado (`ward-rascunho.html`).
3. Criar, editar e excluir projetos e as partes de cada um. Cada parte tem nome, rótulo do provedor, endereço verificado e posição.
4. Verificação HTTP de cada parte a cada 1 minuto, com o status no card.
5. Alertas por projeto: **e-mail** e **Discord** funcionando; **WhatsApp** visível, mas desativado ("em breve").
6. Em produção no Cloud Run, vigiando o Pack.

**Fora do escopo (vem depois):**

- Integrações com Cloudflare, Cloud Run e Neon, com o estado "dormindo" (fase 2).
- Detalhes ao clicar numa caixa.
- Mapa arrastável (React Flow).
- WhatsApp funcionando.
- Página de status pública.
- Planos e pagamento.
- Verificação a partir de várias regiões.
- Login próprio com e-mail e senha.

**Seria fracasso, mesmo funcionando:**

- O Ward cair junto com o que ele vigia.
- Alarmes falsos por uma oscilação de um minuto.
- Uma enxurrada de alertas repetidos durante uma queda.
- O Ward virar uma porta para alguém chamar endereços internos do Google Cloud (SSRF).
- O banco do próprio Ward nunca dormir e estourar a cota grátis do Neon.
- Um visual genérico, de "site feito por IA".

## Restrições

- Java 21 + Spring Boot (mesma linha do Pack). O backend é a parte central do portfólio.
- Custo perto de zero: Cloud Run, que desliga quando parado, e Neon grátis.
- Visual baseado no projeto **Tesseract** (`Projects/Ideas/(Frontend)Tesseract`), conforme o rascunho aprovado.
- Documentação em português: README, diagramas `.svg` e `FERRAMENTAS.md` (regras do `CLAUDE.md` global).
- Nenhuma ferramenta instalada de vez.
- Antes de qualquer `git init` ou commit, perguntar a branch e o jeito de commitar.

## Abordagens consideradas

**Onde roda o verificador (escolhido por Leony: Cloud Run + Cloud Scheduler):**

| Opção | Prós | Contras |
|---|---|---|
| **Cloud Run + Cloud Scheduler chamando `/interno/verificar` a cada minuto** (escolhida) | Custo perto de zero, tudo em Java, mesmo esquema do Pack | Depende do Scheduler. Exige cuidado para não manter o Neon sempre acordado (ver [Verificação e status](#verificação-e-status)) |
| Cloud Run com 1 instância sempre ligada e `@Scheduled` | Mais simples | Custo fixo todo mês |
| Worker da Cloudflare com Cron | Grátis | Verificação fora do Java. Roda na mesma Cloudflare do site do Pack, então cai junto com ele |

**Como o frontend chega ao navegador (decisão do Claude, para Leony conferir):**

| Opção | Prós | Contras |
|---|---|---|
| **SPA (Vite + React) servida pelo próprio Spring Boot, num único serviço Cloud Run** (escolhida) | Mesma origem: cookie de sessão simples, sem CORS e sem BFF. Um deploy só. O Ward não depende da Cloudflare, que também hospeda o que ele vigia | Sem renderização no servidor (SSR). Num painel com login, isso não faz falta |
| TanStack Start na Cloudflare, chamando a API (BFF, como no Pack) | Repete o que ele já conhece | Dois deploys, uma chave BFF e um cookie entre domínios. E se a Cloudflare cair, o painel cai junto com o site do Pack |
| Next.js na Vercel | Popular | Os mesmos problemas de origem cruzada, e mais um provedor |

## O que o usuário vê

Rascunho de referência: o arquivo `ward-rascunho.html`, aprovado em 2026-11-19 (cópia em `docs/rascunho/ward-rascunho.html`).

```
/entrar                     /                                   (modal)
┌──────────────┐   ┌──────────────────────────────────────┐   ┌─ Novo projeto ──────┐
│ Ward         │   │ Seus projetos         [+ Novo projeto]│   │ Nome / Descrição    │
│ [GitHub]     │──►│ ┌ Pack ── 1 fora ┐ ┌ Portfolio ───┐  │   │ 01 Site    https://.│
│ [Google]     │   │ │ ◆ Site    84ms │ │ ◆ Site  61ms │  │   │ 02 API     https://.│
└──────────────┘   │ │   ┊ (vermelho) │ └──────────────┘  │   │ 03 Banco   (vazio)  │
                   │ │ ◆ API     503  │  [ + Adicionar ]  │   │ [+ Parte]           │
                   │ │   │            │                   │   │ Notificações:       │
                   │ │ ◇ Banco  sem v.│                   │   │ ☑ E-mail ☑ Discord  │
                   │ └────────────────┘                   │   │ ☐ WhatsApp (em breve)│
                   └──────────────────────────────────────┘   └─────────────────────┘
```

- **Login (`/entrar`):** dois botões, "Entrar com GitHub" e "Entrar com Google".
- **Painel (`/`):**
  - topo com o logo, o nome e o avatar, e "Sair";
  - totais (no ar, fora, sem verificação);
  - cards dos projetos e um card "Adicionar projeto".
- **Card do projeto:**
  - nome, descrição e um resumo ("tudo no ar" ou "N fora");
  - as partes empilhadas na ordem, ligadas por setas;
  - no rodapé, a quantidade de partes e a última verificação;
  - um menu com "Editar", "Notificações" e "Excluir".
- **Status de uma parte (losango):**

  | Status | Aparência |
  |---|---|
  | no ar | menta `#9cffc8` |
  | fora | vermelho `#ff6b81`, pulsando |
  | sem verificação | contorno cinza tracejado (parte sem endereço) |
  | verificando | ciano, ainda sem resultado (depois que o Ward liga) |

- **Seta entre duas partes:** tracejada em vermelho se a parte de baixo estiver fora; com um pulso ciano correndo se ambas estiverem no ar; cinza nos outros casos.
- **Modal de projeto** (criar e editar): nome, descrição e partes. Cada parte tem nome, rótulo do provedor (texto livre, ex.: "Google Cloud Run") e endereço opcional; as partes podem ser adicionadas, removidas e reordenadas.
- **Modal de notificações:**

  | Canal | Configuração |
  |---|---|
  | E-mail | liga e desliga; o destino padrão é o e-mail da conta |
  | Discord | liga e desliga; URL do webhook |
  | WhatsApp | desativado, com o selo "em breve" |

  Botão "Enviar teste" para cada canal ativo.

- O painel se atualiza sozinho a cada 30 s.
- Funciona no celular (cards em uma coluna) e respeita `prefers-reduced-motion`.

## Arquitetura

```
Navegador ──► Cloud Run "ward" (southamerica-east1, máx. 1 instância)
                ├─ Spring Boot: /api/**, /oauth2/**, /interno/**
                └─ SPA estática (build do frontend dentro do jar)
                     │
Cloud Scheduler ─────┘ POST /interno/verificar, a cada 1 min (com chave)
                     │
                     ├─► Neon São Paulo (PostgreSQL próprio do Ward) + Flyway
                     ├─► endereços das partes (GET, verificação HTTP)
                     ├─► Resend (e-mail)
                     └─► Discord (webhook)
```

- **Região `southamerica-east1` (São Paulo)**, a mesma do Pack, com o banco no Neon de São Paulo (`aws-sa-east-1`). Assim a latência medida é a de quem acessa do Brasil e o banco fica perto do servidor. Uma queda da região inteira derruba o Ward junto com o Pack; isso é raro e fica para a verificação de várias regiões (fase 4).
- **Máximo de 1 instância:** o estado atual das verificações fica em memória (ver abaixo), e assim não há duas instâncias com estados diferentes.
- **Ponto conhecido:** o Ward e o Pack usam ambos o Neon e a mesma região do Cloud Run. Se o Neon inteiro cair, o painel do Ward cai. A verificação continua em memória, mas os canais de alerta de cada projeto são lidos do banco na hora do aviso, então os alertas também não saem. (Corrigido na Tarefa 6: a versão anterior deste texto dizia que os alertas sairiam.) Guardar os canais em memória resolveria isso; fica como melhoria.

### Estrutura de pastas

```
Ward/
├── README.md
├── FERRAMENTAS.md          (gcloud, para configurar Cloud Run, Scheduler e segredos)
├── Dockerfile              (multi-stage: build do frontend → build do backend → imagem final)
├── .github/workflows/ci-cd.yml
├── docs/                   (rascunho, specs e plans)
├── backend/
│   ├── pom.xml
│   ├── src/main/java/com/leonycosta/ward/...
│   ├── src/main/resources/db/migration/   (Flyway)
│   └── docs/               (diagramas .svg)
└── frontend/
    ├── package.json
    ├── src/
    └── docs/               (diagramas .svg)
```

## Backend

**Stack:**

- Java 21, Spring Boot 4.1, com *virtual threads* ligadas (`spring.threads.virtual.enabled=true`).
- Spring Web, Data JPA, Validation, Security, OAuth2 Client e Spring Session JDBC.
- PostgreSQL 18 e Flyway.
- Testes com JUnit, Mockito, MockMvc e Testcontainers.
- Maven.

**Pacotes por funcionalidade** (mesmo padrão do Pack):

| Pacote | Responsabilidade |
|---|---|
| `auth` | Configuração do Spring Security e OAuth2. Serviço que cria ou encontra o usuário no login e liga GitHub e Google pelo e-mail verificado. Lista de e-mails permitidos |
| `usuario` | Entidade, repositório e `GET /api/eu` |
| `projeto` | Entidades `Projeto` e `Parte`, CRUD e DTOs |
| `verificacao` | `Verificador` (interface), `VerificadorHttp`, `EstadoAtual` (memória), `ServicoVerificacao`, `ProtecaoSsrf`, `/interno/verificar` |
| `alerta` | `CanalAlerta` (entidade), `Notificador` (interface) com `NotificadorEmail` e `NotificadorDiscord`, e `ServicoAlerta` (quando avisar) |
| `cripto` | AES-GCM para guardar os webhooks |
| `config` | Ajustes gerais e o tratador de erros (`ProblemDetail`) |

**Interface `Verificador`:** é o ponto de extensão para a fase 2. Hoje só existe a `VerificadorHttp`; na fase 2 entram `VerificadorNeon`, `VerificadorCloudRun` e outras. Uma parte sem endereço não tem verificador e fica "sem verificação".

### Banco (Flyway, `V1__inicial.sql`)

| Tabela | Colunas principais |
|---|---|
| `usuario` | `id`, `email` (único), `nome`, `avatar_url`, `criado_em` |
| `login_externo` | `id`, `usuario_id` → usuario, `provedor` (`GITHUB` ou `GOOGLE`), `id_externo`; único em (`provedor`, `id_externo`) |
| `projeto` | `id`, `usuario_id` → usuario, `nome`, `descricao`, `criado_em`, `atualizado_em` |
| `parte` | `id`, `projeto_id` → projeto (excluída junto com o projeto), `nome`, `provedor_rotulo`, `url` (pode ser nula), `posicao` |
| `evento_status` | `id`, `parte_id` → parte (excluído junto), `status` (`NO_AR` ou `FORA`), `ocorrido_em`, `codigo_http`, `erro`, `latencia_ms` |
| `canal_alerta` | `id`, `projeto_id` → projeto (excluído junto), `tipo` (`EMAIL`, `DISCORD`, `WHATSAPP`), `ativo`, `destino_cifrado` (bytea, AES-GCM); único em (`projeto_id`, `tipo`) |
| `SPRING_SESSION*` | tabelas padrão do Spring Session JDBC |

As setas não ficam numa tabela: elas seguem a `posicao` das partes (uma cadeia em linha reta). As ligações livres, com ramificação, chegam junto com o React Flow.

### Rotas

| Método e caminho | O que faz |
|---|---|
| `GET /oauth2/authorization/github`, `/oauth2/authorization/google` | Inicia o login (Spring) |
| `POST /api/sair` | Encerra a sessão |
| `GET /api/eu` | Dados do usuário logado |
| `GET /api/projetos` | Projetos do usuário, com as partes e o status atual de cada uma, e a hora da última verificação |
| `POST /api/projetos` | Cria um projeto com as suas partes |
| `PUT /api/projetos/{id}` | Substitui nome, descrição e lista de partes. As partes que continuam mantêm o `id` |
| `DELETE /api/projetos/{id}` | Exclui o projeto |
| `GET /api/projetos/{id}/alertas` | Canais do projeto. O webhook volta mascarado (`…/abc123`) |
| `PUT /api/projetos/{id}/alertas` | Salva os canais. Rejeita `WHATSAPP` com `ativo=true` |
| `POST /api/projetos/{id}/alertas/{tipo}/teste` | Envia uma mensagem de teste |
| `POST /interno/verificar` | Chamado pelo Scheduler: verifica tudo e dispara os alertas |
| `GET /actuator/health/liveness` | Saúde do Ward. Não consulta o banco |
| `GET /**` | Devolve a SPA, com o `index.html` como *fallback* das rotas do frontend |

**Dono de cada projeto:** toda consulta de projeto filtra por `usuario_id` do logado. O projeto de outra pessoa responde **404**, e não 403, para não revelar que ele existe.

**Limites:** sem limite de projetos (limites por plano só se virar SaaS). Até 10 partes por projeto, configurável, só para proteger o ciclo de verificação.

## Frontend

**Stack:**

- React 19, Vite, TypeScript.
- **TanStack Router** (rotas) e **TanStack Query** (dados e atualização a cada 30 s).
- **Tailwind 4**.
- **Motion** para a entrada dos cards, a troca de cor do status e a abertura dos modais.
- Fontes Syne e Manrope via `@fontsource`.

**Visual:** os tokens do Tesseract.

| Token | Valor |
|---|---|
| fundo | `#05050a` |
| texto | `#ecebf3` |
| ciano | `#62f0ff` |
| violeta | `#8f76ff` |
| menta | `#9cffc8` |
| vermelho de "fora" | `#ff6b81` |

Também vêm do Tesseract os cartões de vidro, os losangos como marcadores e a grade fina de fundo. **Sem** a cena 3D do Tesseract: num painel, ela atrapalharia a leitura.

**Desenvolvimento:** o Vite roda em `:5173` e repassa `/api`, `/oauth2` e `/login` para o Spring em `:8080`, então o navegador vê uma origem só.

**Produção:** `npm run build` gera `frontend/dist`, que o Dockerfile copia para `backend/src/main/resources/static` antes do build do jar.

## Verificação e status

**Ciclo (`ServicoVerificacao.verificarTudo()`):**

1. Carrega todas as partes que têm endereço. A lista fica em **cache em memória** e é recarregada quando um projeto muda ou, por segurança, a cada 6 h (uma recarga a cada 10 min manteria o Neon acordado, porque ele só dorme depois de 5 min sem uso).
2. Verifica todas em paralelo (*virtual threads*).
   - Cada verificação é um `GET` com tempo limite de 10 s, seguindo até 3 redirecionamentos, cada um conferido pela proteção SSRF.
   - **No ar** = resposta 2xx ou 3xx final. **Fora** = qualquer outra resposta, tempo esgotado ou erro de conexão.
3. Atualiza o `EstadoAtual` em memória: status, latência, código, hora e falhas seguidas.
4. **Grava no banco só quando o status muda** (`evento_status`). Sem mudança, o banco não é tocado. É isso que deixa o Neon do Ward dormir.
5. Repassa as mudanças ao `ServicoAlerta`.

**Quem chama o ciclo:**

- Em produção, `POST /interno/verificar`, chamado pelo Cloud Scheduler.
- No desenvolvimento, um `@Scheduled` ativado pelo perfil `local`.
- Uma trava impede dois ciclos ao mesmo tempo. Se um ciclo ainda estiver rodando, o seguinte é ignorado.

**Depois que o Ward liga (*cold start*):**

- O estado em memória começa vazio, e as partes aparecem como "verificando".
- O último status gravado em `evento_status` é carregado para saber se já havia um alerta de queda aberto. Assim, um reinício não repete o alerta.

**Histórico no MVP:** só os eventos de mudança. A tela de histórico fica para a fase 2.

## Alertas

| Situação | O que o Ward faz |
|---|---|
| A parte falha **2 vezes seguidas** | Status vira **fora** e sai **um** alerta "caiu" para cada canal ativo do projeto |
| Primeira resposta boa depois de um alerta de queda | Alerta "voltou", com o tempo que ficou fora |
| Falha uma vez só e volta | Sem alerta |
| A parte continua fora | Sem repetir o alerta |

**Mensagem:**

- o projeto, a parte, o endereço, o código ou erro e a hora (em `America/Sao_Paulo`);
- um link para o painel.

**Canais:**

| Canal | Como envia |
|---|---|
| E-mail | Pela API do **Resend**. Destino padrão: o e-mail da conta. Sem domínio verificado, o Resend só entrega no e-mail do dono da conta Resend, o que basta no MVP |
| Discord | `POST` no webhook com um *embed* (vermelho para "caiu", menta para "voltou") |
| WhatsApp | Existe no `enum` e na tela, sempre desativado |

Uma falha ao enviar fica no log e não interrompe o ciclo nem os outros canais.

## Segurança

**Login:**

- `oauth2Login` do Spring com GitHub (escopo `read:user user:email`) e Google (OIDC, `openid email profile`).
- Só entram e-mails **verificados** pelo provedor.

**Quem pode entrar:**

- Uma lista de e-mails permitidos (`WARD_EMAILS_PERMITIDOS`).
- Fora da lista, o login é recusado e a tela mostra "acesso não autorizado".
- A lista some quando houver várias contas (fase 3).

**Sessão:**

- Cookie `HttpOnly`, `Secure`, `SameSite=Lax`, guardado no Postgres (Spring Session JDBC), para sobreviver aos reinícios do Cloud Run.
- CSRF ligado, com o token em cookie para a SPA.

**`/interno/verificar`:**

- Exige o cabeçalho `X-Ward-Chave`, comparado em tempo constante.
- A chave fica no Secret Manager e é passada ao Scheduler.

**Proteção SSRF:** essencial no Cloud Run, onde `169.254.169.254` entrega credenciais.

- Só `http` e `https`.
- O nome é resolvido e o pedido é recusado se **qualquer** IP for privado, de loopback, *link-local*, de multicast ou reservado (IPv4 e IPv6).
- A regra vale também para cada redirecionamento.
- Conferido ao salvar a parte e de novo a cada verificação.

**Webhooks do Discord:**

- Cifrados com AES-GCM antes de gravar.
- A chave mestra fica em `WARD_CHAVE_MESTRA` (Secret Manager) e nunca vai para o código ou o log.
- A API nunca devolve o webhook inteiro.

**Segredos:** a chave do Resend e as credenciais do GitHub e do Google ficam todas no Secret Manager. Os arquivos `.env` locais ficam no `.gitignore` e nunca são impressos.

## Testes

**Backend:**

- Unidade, com Mockito: a regra de alerta (2 falhas, um aviso por queda, "voltou"), a `ProtecaoSsrf` (tabela de IPs e redirecionamento para um IP interno), a criptografia e a ligação de contas pelo e-mail.
- Integração, com Testcontainers e Postgres: CRUD de projetos com o filtro por dono (o projeto de outra pessoa dá 404), o Flyway, a gravação só na mudança e a carga do estado depois do *cold start*.
- HTTP com MockMvc: rotas protegidas exigem login (com usuário OAuth2 simulado), CSRF e chave do `/interno/verificar`.
- A verificação HTTP contra um servidor falso (MockWebServer ou WireMock).

**Frontend:** Vitest + Testing Library para o card (cores dos status, setas, resumo) e os modais.

**CI:** GitHub Actions com testes do backend, testes do frontend e CodeQL. O deploy no Cloud Run acontece só em push na `main`, como no Pack.

## Documentação do projeto

Feita junto com o código, conforme o `CLAUDE.md` global.

| Documento | Conteúdo |
|---|---|
| `README.md` | Raiz do projeto |
| `backend/README.md`, `frontend/README.md` | Cada parte |
| `backend/docs/` | `estrutura-pastas.svg`, `fluxo.svg` (exemplo: um ciclo de verificação que detecta uma queda e manda o alerta no Discord), `rotas.svg`, `erd.svg`, `estrutura-pacotes.svg` |
| `frontend/docs/` | `estrutura-pastas.svg`, `fluxo.svg` (exemplo: criar um projeto pelo modal até o card aparecer), `rotas.svg` |
| `FERRAMENTAS.md` | O `gcloud` |

## Decisões tomadas pelo Claude

Para Leony conferir:

1. **SPA servida pelo Spring Boot**, e não TanStack Start na Cloudflare (ver [Abordagens](#abordagens-consideradas)). Aprovado por Leony: centralizar num lugar só.
2. **Status em memória e gravação só na mudança**, para o Neon do Ward poder dormir. Com 1 instância no máximo.
3. **Lista de e-mails permitidos** no login, enquanto o Ward for só seu.
4. **Ligar GitHub e Google pelo e-mail verificado.** E-mails diferentes geram contas separadas.
5. **2 falhas seguidas** para considerar a parte fora; um alerta por queda e outro quando volta.
6. **Região `southamerica-east1`** (decidido por Leony: perto dos usuários e do banco).
7. **Partes em linha reta** (setas pela ordem), sem ramificação no MVP.
8. **Limites:** sem limite de projetos (decidido por Leony); até 10 partes por projeto.
9. **Neon do Pack** entra como parte sem endereço ("sem verificação") até a fase 2.
10. **Pacote base `com.leonycosta.ward`** (mesmo padrão do Pack, `com.leonycosta.packapi`).

## Deixado para quem constrói

- Classes do Tailwind, nomes de componentes React e a organização interna do `src/` do frontend.
- Biblioteca de servidor falso nos testes (MockWebServer ou WireMock).
- Texto exato das mensagens de alerta, seguindo os campos acima.
- Detalhes do Dockerfile e do workflow de CI, seguindo o padrão do Pack.

## Ideias para depois do MVP

Guardadas por Leony em 2026-11-19, para quando o MVP estiver funcionando. Não fazem parte do MVP.

### Integrações com os provedores, sem a conta do dono (fase 2)

O MVP vigia de fora (um `GET` na URL pública). Para os detalhes (deploy no ar, memória, banco dormindo, cota), o Ward usa as APIs oficiais com permissão **só de leitura**, que o dono concede e revoga:

| Provedor | Como o dono dá acesso | O que o Ward lê |
|---|---|---|
| Google Cloud (Cloud Run) | Adiciona a conta de serviço do Ward no IAM do projeto dele, com `Cloud Run Viewer`, `Monitoring Viewer` e `Logs Viewer`. Nenhuma chave é trocada | Revisão/commit no ar, CPU, memória, erros nos logs |
| Cloudflare | API Token só de leitura (ex.: `Account Analytics: Read`, `Workers Scripts: Read`) | Último deploy, requisições e erros em 24 h (GraphQL Analytics) |
| Neon | API key (conferir se existe chave só de leitura ou limitada a um projeto) | Ativo ou dormindo, tamanho, horas da cota, sem acordar o banco |

Tokens guardados cifrados (AES-GCM), como os webhooks do MVP.

### Ligar o repositório e o mapa aparecer sozinho (fase 2.5)

1. O usuário liga um repositório do GitHub, por um **GitHub App** só de leitura (conteúdo e Actions, só nos repositórios escolhidos), e nunca pelo escopo `repo` do login, que dá escrita em tudo.
2. O Ward lê pistas no código: `wrangler.jsonc` (Worker da Cloudflare), workflow com deploy no Cloud Run, `pom.xml` com Actuator (sugere `/actuator/health/liveness`), Flyway + PostgreSQL, `vercel.json`, `netlify.toml`, `render.yaml`, `fly.toml`, `supabase/config.toml`, `docker-compose.yml`.
3. Ele propõe um **mapa rascunho** ("achei Cloudflare → Cloud Run → PostgreSQL, confere?"), e o usuário confirma e completa o que faltar.
4. Com as integrações da fase 2, completa as URLs sozinho (ex.: a API do Cloud Run devolve a URL do serviço a partir do nome).
5. Bônus: os webhooks de deploy do GitHub mostram no card "deploy do commit X em andamento".

Limite: o repositório diz **quais** partes existem, mas raramente a URL pública e nunca as credenciais. Por isso a confirmação do usuário é necessária.

### Ao clicar numa caixa: os serviços do provedor, cada um com o seu status

Pedido por Leony em 2026-11-19. Exemplo: o Pack usa vários serviços dentro do Google Cloud (Cloud Run, bucket do Cloud Storage, Cloud Scheduler, Secret Manager). Ao clicar na caixa, abre a lista desses serviços, cada um com ✓ (ok), ✕ (problema) ou ○ (sem como verificar).

- **Descobrir os serviços sozinho**, pela API de inventário do provedor (ex.: Cloud Asset Inventory no Google), sem cadastro manual.
- **Status por tipo de serviço:** Cloud Run = revisão "Ready" e commit no ar; Scheduler = última execução deu certo; bucket e segredo = existe e responde (a tela deixa claro que ✓ aí não é "está funcionando"); incidente na região pela API de saúde do provedor.
- **Modelo de dados:** a caixa vira um provedor com serviços filhos. Planejar junto com as integrações.

### Ordem das integrações por plataforma

Decidido por Leony: **primeiro deixar o MVP rodando**. Depois, integrar as plataformas do Pack: **Google Cloud, Cloudflare e Neon**. As outras entram aos poucos, cada uma como uma implementação nova de `Verificador`, sem mexer nas demais.

| Plataforma | Acesso só de leitura | Listar serviços | Status |
|---|---|---|---|
| Google Cloud | Conta de serviço do Ward no IAM (sem chave trocada) | Cloud Asset Inventory | APIs de cada serviço + Service Health |
| AWS | IAM Role assumido pelo Ward, `ReadOnlyAccess` (sem chave trocada) | Resource Explorer / AWS Config | CloudWatch + AWS Health |
| Azure | Service principal com `Reader` | Azure Resource Graph | Azure Monitor + Resource Health |
| Oracle (OCI) | Usuário/grupo com políticas de leitura | Resource Search | Monitoring + Health Checks |
| Cloudflare | API Token só de leitura | Workers, Pages, R2, D1, KV | Analytics + status dos deploys |
| Vercel, Render, Railway, Fly.io, Netlify | API Token | Projetos/serviços e deploys | Estado do último deploy |
| Neon, Supabase | API key | Projetos e bancos | Ativo/dormindo, tamanho, cota |

Piso para qualquer plataforma: a página de status pública dela (muitas têm API) mostra incidentes na região, mesmo sem integração.
