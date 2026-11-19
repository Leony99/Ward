# Ward: backend

API, login, verificação das partes e alertas do Ward, em Java 21 + Spring Boot 4.1. Em produção, este mesmo app também serve as telas (a SPA do `frontend/`, compilada para dentro do jar).

## Sumário

- [Diagramas](#diagramas)
- [Como rodar](#como-rodar)
- [Configuração (.env)](#configuração-env)
- [Login com GitHub e Google](#login-com-github-e-google)
- [Rotas](#rotas)
- [Pacotes](#pacotes)
- [Banco](#banco)
- [Testes](#testes)

## Como rodar

```bash
cp .env.example .env          # e troque os valores (ver abaixo)
docker compose up -d db       # PostgreSQL na porta 5433
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

O perfil `local` desliga o `secure` do cookie de sessão (o localhost é http) e liga a verificação automática a cada minuto (em produção, quem dispara é o Cloud Scheduler).

## Configuração (.env)

O `.env` fica só no seu computador (está no `.gitignore`). O modelo, com explicação de cada valor, é o [.env.example](.env.example).

| Variável | Para quê |
|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | Banco PostgreSQL |
| `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET` | Login com GitHub |
| `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` | Login com Google |
| `WARD_EMAILS_PERMITIDOS` | Quem pode entrar (e-mails ou `@dominio.com`, separados por vírgula). Vazio, ninguém entra |
| `WARD_CHAVE_MESTRA` | Chave AES de 32 bytes em Base64 que cifra os destinos dos alertas (`openssl rand -base64 32`). Obrigatória |
| `WARD_CHAVE_INTERNA` | Chave do cabeçalho `X-Ward-Chave` que o Cloud Scheduler manda em `POST /interno/verificar`. Obrigatória |
| `RESEND_API_KEY` | Envio de e-mail pelo Resend. Vazio, o e-mail fica desligado |
| `WARD_EMAIL_REMETENTE` | Remetente dos e-mails (padrão `Ward <onboarding@resend.dev>`) |
| `WARD_URL_PAINEL` | Link do painel no fim de cada alerta |

## Login com GitHub e Google

Não há e-mail e senha: a pessoa entra pelo GitHub ou pelo Google, e o Spring Security cuida do vai e volta (OAuth2).

1. A tela manda o navegador para `/oauth2/authorization/github` (ou `google`).
2. O provedor pergunta à pessoa se ela autoriza e devolve o navegador para `/login/oauth2/code/{github|google}`.
3. `UsuarioOAuth2Service` (GitHub) ou `UsuarioOidcService` (Google) pega o e-mail **verificado** da conta e chama `ServicoLoginExterno.entrar`, que:
   - recusa e-mail não verificado ou fora de `WARD_EMAILS_PERMITIDOS` (a tela recebe `/entrar?erro=nao-autorizado`: "Esta conta não tem acesso ao Ward.");
   - devolve o mesmo usuário se a pessoa já entrou antes por esse provedor;
   - liga ao usuário existente se ela já entrou pelo outro provedor com o mesmo e-mail;
   - senão, cria o usuário.
4. A sessão fica no PostgreSQL (Spring Session JDBC), para sobreviver aos reinícios do Cloud Run.

Qualquer outra falha no login (a pessoa cancelou no GitHub ou no Google, ou o GitHub não respondeu em 10 s) volta para `/entrar?erro=falha-no-login`: "Não foi possível entrar. Tente de novo." Quem decide é a `FalhaNoLogin`.

**Tirar o acesso de alguém que já entrou:** remover o e-mail de `WARD_EMAILS_PERMITIDOS` só impede **novos** logins; a sessão de quem já está logado continua valendo por até 30 dias. Para encerrar na hora:

1. tire o e-mail de `WARD_EMAILS_PERMITIDOS` (no `.env` ou nas variáveis do Cloud Run) e reinicie o Ward;
2. apague as sessões no banco (no Neon: painel → SQL Editor):

   ```sql
   DELETE FROM spring_session;   -- encerra TODAS as sessões (os atributos saem em cascata)
   ```

   Todos precisam entrar de novo; quem continua na lista entra normalmente, e quem saiu é recusado. (Apagar só a sessão de uma pessoa exige saber o id dela no provedor, que fica em `principal_name`; com um dono só, apagar todas é mais simples.)

Se o usuário for apagado do banco com a sessão ainda viva, `GET /api/eu` responde **401** e a tela volta para o login.

**Criar as credenciais:**

| Provedor | Onde | Endereço de retorno (desenvolvimento) |
|---|---|---|
| GitHub | github.com → Settings → Developer settings → OAuth Apps → New OAuth App | `http://localhost:5173/login/oauth2/code/github` |
| Google | console.cloud.google.com → APIs e serviços → Tela de consentimento OAuth (modo de teste, com o seu e-mail como usuário de teste) → Credenciais → ID do cliente OAuth → Aplicativo da Web | `http://localhost:5173/login/oauth2/code/google` |

O endereço usa a porta 5173 (a da tela no desenvolvimento): o Vite repassa `/oauth2` e `/login/oauth2` para o Spring na 8080.

**CSRF:** toda escrita (`POST`, `PUT`, `DELETE`) precisa do cabeçalho `X-XSRF-TOKEN` com o valor do cookie `XSRF-TOKEN`. A tela faz isso sozinha.

## Rotas

| Método e caminho | Login | O que faz |
|---|---|---|
| `GET /oauth2/authorization/{github\|google}` | não | Começa o login |
| `GET /api/eu` | sim | Quem está logado: `{id, email, nome, avatarUrl}` |
| `POST /api/sair` | sim | Encerra a sessão (204) |
| `GET /api/projetos` | sim | O painel: `{ultimaVerificacao, projetos: [{id, nome, descricao, partes: [...]}]}` |
| `POST /api/projetos` | sim | Cria um projeto com as partes (201) |
| `PUT /api/projetos/{id}` | sim | Substitui nome, descrição e partes (200) |
| `DELETE /api/projetos/{id}` | sim | Exclui o projeto, as partes, o histórico e os canais (204) |
| `GET /api/projetos/{id}/alertas` | sim | Os 3 canais do projeto: `[{tipo, ativo, destinoMascarado, disponivel}]` |
| `PUT /api/projetos/{id}/alertas` | sim | Salva os canais: `[{tipo, ativo, destino}]` |
| `POST /api/projetos/{id}/alertas/{EMAIL\|DISCORD}/teste` | sim | Envia uma mensagem de teste (204; 400 se o canal estiver desligado; 502 se o canal recusar) |
| `POST /interno/verificar` | chave | Um ciclo de verificação. Exige o cabeçalho `X-Ward-Chave`; sem ele, 401. Responde `{"executado": true}` (ou `false` se outro ciclo já estava rodando) |
| `GET /actuator/health/liveness` | não | O Ward está de pé (não consulta o banco) |

Sem login, qualquer `/api/**` responde **401** em JSON (`{"status":401,"title":"Não autenticado"}`), e não um redirecionamento.

**Erros:** sempre em `ProblemDetail` (`{status, title, detail}`); a tela mostra o `detail`.

| Situação | Resposta |
|---|---|
| Projeto inexistente **ou de outro usuário** | 404 (os dois iguais, para não revelar que o projeto existe) |
| Campo vazio ou longo demais | 400, com o campo e o motivo |
| Mais de 10 partes | 400 |
| Endereço inválido ou bloqueado pela proteção SSRF | 400, citando o nome da parte |
| `PUT` com o id de uma parte de outro projeto | 400 |

**Projeto e partes (pedido):**

```json
{
  "nome": "Pack",
  "descricao": "Loja de roupas",
  "partes": [
    { "id": null, "nome": "Site", "provedorRotulo": "Cloudflare Workers", "url": "https://pack-loja.pack-frontend.workers.dev" },
    { "id": null, "nome": "PostgreSQL", "provedorRotulo": "Neon", "url": null }
  ]
}
```

- A ordem da lista é a ordem das caixas (e das setas) no card.
- No `PUT`, uma parte com `id` continua sendo a mesma; sem `id` é nova; a que não vier é apagada.
- `url` vazia ou nula: a parte fica "sem verificação".
- Cada parte na resposta traz `status` (`NO_AR`, `FORA`, `SEM_VERIFICACAO`, `VERIFICANDO`), `codigoHttp`, `latenciaMs`, `erro` e `verificadoEm`.

## Pacotes

| Pacote | O que tem |
|---|---|
| `auth` | `SecurityConfig` (regras de acesso), `ServicoLoginExterno` (quem pode entrar e ligação das contas), `UsuarioOAuth2Service` (GitHub), `UsuarioOidcService` (Google), `UsuarioLogado` (lê o id do usuário logado), `FalhaNoLogin` (para onde a tela volta se o login falhar) |
| `usuario` | `Usuario`, `LoginExterno`, repositórios e `EuController` |
| `projeto` | `Projeto`, `Parte`, `ServicoProjeto` (regras: dono, limite de partes, SSRF), `ProjetoController`, os DTOs e o evento `ProjetoAlterado` |
| `config` | `TratadorDeErros` (respostas `ProblemDetail`), `NaoEncontradoException` (404), `RegraVioladaException` (400), `SpaController` (devolve as telas), `ClienteHttp` (tempo limite de 10 s nas chamadas para GitHub, Resend e Discord) |
| `alerta` | `CanalAlerta` e `ServicoCanais` (canais de cada projeto), `Notificador` com `NotificadorEmail` (Resend) e `NotificadorDiscord` (webhook), `TextoAlerta` (o texto das mensagens) |
| `cripto` | `Cifra` (AES-GCM) e `CriptoConfig` (lê a chave mestra) |
| `verificacao` | `ServicoVerificacao` (o ciclo), `RegraDeAlerta` (quando cai, quando avisa), `EstadoAtual` (status em memória), `CachePartes` (partes vigiadas em memória), `Verificador` e `VerificadorHttp` (o GET), `ProtecaoSsrf`, `EventoStatus` (histórico das mudanças), `VerificacaoController` (`/interno/verificar`), `VerificacaoAgendada` (o minuto a minuto no perfil local) |

## Canais de alerta

Cada projeto escolhe por onde avisa:

| Canal | Destino | Regras |
|---|---|---|
| E-mail | Um e-mail; vazio = o e-mail da conta | Enviado pela API do Resend |
| Discord | A URL de um webhook do canal | Só aceita `https://discord.com/api/webhooks/...` (ou `discordapp.com`) |
| WhatsApp | — | Aparece com `disponivel: false` e não pode ser ligado (em breve) |

- **Destinos cifrados:** ficam no banco com AES-GCM (`Cifra`), com a chave mestra fora do código. O webhook do Discord funciona como uma senha (quem tem a URL posta no canal), então a API só devolve o final dele (`…/xyz_9`).
- **Editar sem reenviar o webhook:** um `destino` nulo mantém o que já está salvo.
- **Texto das mensagens** (igual nos dois canais): título `Pack API caiu — Pack`, endereço, motivo (`HTTP 503` ou o erro), hora em `America/Sao_Paulo` e o link do painel. No "voltou", também quanto tempo ficou fora.
- **Falhas:** um canal que recusa ou não responde em 10 s vira `FalhaNoEnvio`, sem expor o destino.

## As telas dentro do Spring

Em produção, o build do frontend fica em `src/main/resources/static/` (o [Dockerfile](../Dockerfile) copia para lá). O Spring serve esses arquivos sozinho: `/` devolve o `index.html` e `/assets/...` devolve os `.js` e `.css`.

As rotas do React, como `/entrar`, não são arquivos. Num F5 nelas, o `SpaController` devolve o `index.html` e o React mostra a tela certa. Só vale para caminhos de um nível e sem ponto. Os caminhos do Spring (`api`, `oauth2`, `login`, `interno`, `actuator`, `error`) nunca viram tela: uma `/api/...` inexistente dá 401 ou 404 em JSON.

## Ciclo de verificação

A cada minuto, o Cloud Scheduler chama `POST /interno/verificar` (no perfil `local`, quem chama é a `VerificacaoAgendada`). `ServicoVerificacao.verificarTudo()`:

1. Pega as partes com endereço do `CachePartes`: uma lista em memória, recarregada quando um projeto muda e, por segurança, a cada 6 h.
2. Para uma parte que ainda não está na memória (o Ward acabou de ligar), lê o último evento dela **no endereço atual**, para saber se uma queda já tinha sido avisada.
3. Verifica todas ao mesmo tempo, cada uma numa virtual thread: uma parte lenta não atrasa as outras.
4. Aplica a `RegraDeAlerta`, guarda o estado novo no `EstadoAtual` e grava no banco **só as mudanças**.
5. Manda os alertas pelos canais ligados do projeto.

**Regra de alerta:**

| Situação | Status | Alerta | Grava no banco |
|---|---|---|---|
| 1ª falha | continua o que era (pode ser só uma oscilação) | — | — |
| 2ª falha seguida | `FORA` | **caiu** | `FORA` (com a hora da 1ª falha) |
| 3ª falha em diante | `FORA` | — | — |
| Resposta boa depois de uma queda avisada | `NO_AR` | **voltou**, com o tempo fora | `NO_AR` |
| Resposta boa sem queda | `NO_AR` | — | só se a parte nunca teve evento |

**Pool de conexões:** `minimum-idle=0` e `idle-timeout` de 1 min no Hikari. Uma conexão parada é fechada, então nada fica segurando o Neon acordado entre um uso e outro.

**Por que o status fica em memória:** gravar a cada minuto manteria o Neon do Ward sempre acordado (ele só dorme depois de 5 min sem uso) e gastaria a cota grátis. Com a memória, o banco só é tocado quando algo muda, quando alguém usa o painel e uma vez quando o Ward liga. Por isso o Cloud Run do Ward roda com **no máximo 1 instância**: duas teriam memórias diferentes.

**Casos que o ciclo cuida:**

- **Ward reiniciou durante uma queda:** o último evento é `FORA`, então não avisa "caiu" de novo; quando a parte voltar, avisa "voltou".
- **Endereço trocado:** o estado daquela parte recomeça, e o endereço novo não herda a queda do antigo (os eventos guardam a URL).
- **Parte removida, mesmo no meio de um ciclo:** o resultado é descartado e não sai alerta.
- **Dois ciclos ao mesmo tempo:** o segundo é ignorado.
- **Canal que falha ou banco fora ao gravar:** vai para o log e o resto do ciclo segue. Os alertas saem mesmo se a gravação do histórico falhar.
- **Banco fora ao carregar o histórico de uma parte** (depois de religar): aquela parte fica de fora do ciclo e é tentada no próximo; as outras seguem. Um alerta que falha (inclusive ao buscar os canais) não impede os outros.

## Verificação HTTP

`VerificadorHttp.verificar(url)` faz um `GET` no endereço da parte, com o OkHttp:

- **No ar:** a resposta final é 2xx ou 3xx.
- **Fora:** 4xx, 5xx, tempo esgotado (10 s), host não encontrado, conexão recusada etc. O motivo vai em `erro`.
- **O corpo não é baixado:** é fechado assim que os cabeçalhos chegam (o tempo limite do Java só vale até eles; um corpo grande ou travado seguraria a verificação).
- **Redirecionamentos:** seguidos à mão, até 3. Mais que isso é "redirecionamentos demais".
- **Nunca lança exceção:** qualquer problema vira um resultado "fora".

**Proteção contra SSRF** (`ProtecaoSsrfPadrao`): o Ward chama endereços que as pessoas cadastram, então precisa garantir que nenhum deles aponte para a rede interna. No Cloud Run, `http://169.254.169.254` entrega as credenciais do próprio servidor. Antes de cada pedido, inclusive em cada redirecionamento:

1. só `http` e `https`, com host e sem usuário e senha na URL;
2. o nome é resolvido, e o endereço é bloqueado se **qualquer** IP for interno: loopback, privado (10/8, 172.16/12, 192.168/16, fc00::/7), link-local (169.254/16, fe80::/10), CGNAT (100.64/10), multicast, reservado, `0.0.0.0`, `::` e o IPv4 dentro de IPv6 (`::ffff:…`, `64:ff9b::…`).

**DNS rebinding fechado:** o GET é feito com o OkHttp, que deixa o Ward escolher quem resolve os nomes. O `Dns` do verificador chama `ProtecaoSsrf.enderecosPermitidos(host)`, que resolve e confere numa operação só, e o OkHttp conecta exatamente nesses IPs. Não há uma segunda consulta ao DNS, então um domínio não consegue responder um IP público na conferência e um interno na conexão (teste `dnsQueTrocaDeIpEntreAConferenciaEAConexaoEBloqueado`). O `HttpClient` do Java não permite isso, por isso o OkHttp.

## Banco

As tabelas são criadas pelo Flyway, a partir de [V1__inicial.sql](src/main/resources/db/migration/V1__inicial.sql). O Hibernate só confere (`ddl-auto=validate`).

| Tabela | O que guarda |
|---|---|
| `usuario` | Quem usa o Ward (e-mail em minúsculas, nome, foto) |
| `login_externo` | Cada forma de entrar de um usuário: (`GITHUB`, id no GitHub), (`GOOGLE`, id no Google) |
| `projeto`, `parte` | Os projetos e as partes de cada um (as caixas do mapa) |
| `evento_status` | Só as mudanças de status (caiu, voltou) |
| `canal_alerta` | Por onde cada projeto avisa, com o destino cifrado |
| `spring_session*` | As sessões de login |

A limpeza das sessões vencidas roda uma vez por dia, às 4h. O padrão do Spring é a cada minuto, o que manteria o Neon sempre acordado.

## Testes

```bash
./mvnw test
```

- Sobem um PostgreSQL descartável no Docker (Testcontainers): o Docker Desktop precisa estar ligado.
- Não usam o `.env`: os valores ficam em [IntegrationTest](src/test/java/com/leonycosta/ward/support/IntegrationTest.java).
- `comoUsuario(id)` faz a chamada como um usuário logado (sessão simulada + CSRF); `novoUsuario()` cria um.

## Diagramas

| Diagrama | O que mostra |
|---|---|
| [docs/estrutura-pastas.svg](docs/estrutura-pastas.svg) | As pastas do backend e o que tem em cada uma |
| [docs/estrutura-pacotes.svg](docs/estrutura-pacotes.svg) | Os pacotes, as classes e quem usa quem |
| [docs/fluxo.svg](docs/fluxo.svg) | O código de um ciclo de verificação, etapa por etapa, até o alerta no Discord |
| [docs/rotas.svg](docs/rotas.svg) | Cada rota: arquivo, o que faz, login e dados |
| [docs/erd.svg](docs/erd.svg) | As tabelas, as colunas e as relações |

Gerados pelos scripts em [docs/geradores](docs/geradores), a partir do código. Quando o código mudar, atualize o script e rode de novo (ver [FERRAMENTAS.md](../FERRAMENTAS.md#python-só-para-os-diagramas)).
