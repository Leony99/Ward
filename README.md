# Ward

O Ward vigia aplicações. Você entra com GitHub ou Google, vê os seus projetos em cards e, dentro de cada card, as partes da arquitetura (ex.: Cloudflare → Cloud Run → Neon), ligadas por setas, cada uma com o seu status. Quando uma parte cai, o Ward avisa pelos canais escolhidos para aquele projeto (e-mail, Discord; WhatsApp em breve).

O diferencial frente a ferramentas como UptimeRobot é mostrar a **arquitetura**, e não só "está no ar?".

> Em construção: MVP. Design em [docs/superpowers/specs/2026-11-19-ward-mvp-design.md](docs/superpowers/specs/2026-11-19-ward-mvp-design.md) e plano em [docs/superpowers/plans/2026-11-19-ward-mvp.md](docs/superpowers/plans/2026-11-19-ward-mvp.md).

## Sumário

- [Stack](#stack)
- [Estrutura](#estrutura)
- [Como rodar](#como-rodar)
- [Testes](#testes)
- [Imagem Docker](#imagem-docker)
- [CI](#ci)
- [Documentos](#documentos)

## Stack

| Parte | Tecnologia |
|---|---|
| Backend | Java 21, Spring Boot 4.1 (Web MVC, Security, OAuth2 Client, Data JPA, Validation, Session JDBC, Actuator), OkHttp (o GET da verificação) |
| Banco | PostgreSQL 18 (Neon em produção), migrações com Flyway |
| Testes do backend | JUnit, Mockito, MockMvc, Testcontainers, MockWebServer |
| Frontend | React 19, Vite, TypeScript, TanStack Router e Query, Tailwind 4, Motion |
| Testes do frontend | Vitest, Testing Library |
| Produção | Um único serviço no Google Cloud Run (`southamerica-east1`), com o Cloud Scheduler disparando a verificação a cada minuto |

## Estrutura

```
Ward/
├── README.md           este arquivo
├── FERRAMENTAS.md      ferramentas externas (Docker Desktop, gcloud, Python dos diagramas)
├── Dockerfile          a imagem única: telas + API num jar só
├── .github/workflows/  CI (testes, CodeQL, imagem e Trivy)
├── backend/            API, login, verificação e alertas (Spring Boot) → backend/README.md
├── frontend/           as telas: login e painel (React + Vite) → frontend/README.md
└── docs/               design, plano, rascunho visual e a base dos geradores de diagramas
```

## Como rodar

Pré-requisitos: Java 21 ou mais novo, Node 22 ou mais novo e Docker Desktop.

```bash
# terminal 1: banco e backend
cd backend
cp .env.example .env          # e troque os valores
docker compose up -d db       # banco na porta 5433
./mvnw spring-boot:run -Dspring-boot.run.profiles=local

# terminal 2: telas
cd frontend
npm install
npm run dev                   # http://localhost:5173
```

Para desligar o banco sem perder os dados: `docker compose stop`.

## Testes

```bash
cd backend
./mvnw test
```

Os testes sobem um PostgreSQL descartável no Docker (Testcontainers), então o Docker Desktop precisa estar ligado. Eles não usam o `.env`.

```bash
cd frontend
npm test
```

## Imagem Docker

Em produção, o Ward é **um único contêiner**: o build das telas vai para dentro do jar do Spring Boot, que serve as telas e a API no mesmo endereço (sem CORS e com o cookie de sessão no mesmo domínio).

```bash
docker build -t ward .        # da raiz do projeto
```

O [Dockerfile](Dockerfile) tem três etapas:

1. **frontend** (Node): `npm ci` e `npm run build` → `dist/`;
2. **backend** (Maven): copia o `dist/` para `src/main/resources/static` e gera o jar;
3. **final** (Java 21, Alpine): só o jar, com usuário sem privilégios.

A cópia para `static/` acontece só dentro da construção: no projeto, `frontend/` e `backend/` continuam separados, e `backend/src/main/resources/static/` fica vazio (está no `.gitignore`). No desenvolvimento nada muda: Vite na 5173, Spring na 8080.

## CI

[.github/workflows/ci-cd.yml](.github/workflows/ci-cd.yml), em todo push e pull request para a `main`:

| Job | O que faz |
|---|---|
| `backend` | `./mvnw test` (Testcontainers usa o Docker da máquina do GitHub) |
| `frontend` | `npm run typecheck`, `npm test` e `npm run build` |
| `codeql` | Análise de segurança do Java e do TypeScript (`security-extended`) |
| `docker` | Monta a imagem e roda o Trivy (reprova vulnerabilidades críticas e altas que já têm correção) |

As ações de terceiros são fixadas pelo SHA do commit. O deploy no Cloud Run entra na etapa de produção.

## Documentos

| Documento | Conteúdo |
|---|---|
| [Backend](backend/README.md) | API, login, verificação, alertas, rotas e banco |
| [Frontend](frontend/README.md) | Telas, como falam com a API e o visual |
| [Ferramentas externas](FERRAMENTAS.md) | Docker Desktop, gcloud e Python (diagramas): para que servem, instalar, usar e remover |

**Diagramas** (gerados pelos scripts em `*/docs/geradores`, a partir do código; para atualizar, ver [FERRAMENTAS.md](FERRAMENTAS.md#python-só-para-os-diagramas)):

| Diagrama | Backend | Frontend |
|---|---|---|
| Estrutura de pastas | [estrutura-pastas.svg](backend/docs/estrutura-pastas.svg) | [estrutura-pastas.svg](frontend/docs/estrutura-pastas.svg) |
| Fluxo do código | [fluxo.svg](backend/docs/fluxo.svg): um ciclo de verificação, da chamada do Scheduler ao alerta no Discord | [fluxo.svg](frontend/docs/fluxo.svg): criar um projeto, do clique ao card |
| Rotas | [rotas.svg](backend/docs/rotas.svg) | [rotas.svg](frontend/docs/rotas.svg) |
| Banco (ERD) | [erd.svg](backend/docs/erd.svg) | — |
| Pacotes e classes | [estrutura-pacotes.svg](backend/docs/estrutura-pacotes.svg) | — |
| [Design do MVP](docs/superpowers/specs/2026-11-19-ward-mvp-design.md) | O que o MVP faz e por quê |
| [Plano do MVP](docs/superpowers/plans/2026-11-19-ward-mvp.md) | As tarefas de implementação |
| [Rascunho visual](docs/rascunho/ward-rascunho.html) | As telas aprovadas (abrir no navegador) |
