# Gera backend/docs/estrutura-pacotes.svg: os pacotes Java, as classes de cada um e quem usa quem.
# Uso (da raiz do projeto): python backend/docs/geradores/gen_estrutura_pacotes.py
# A lista abaixo é escrita à mão a partir de src/main/java/com/leonycosta/ward: se uma classe entrar ou sair,
# atualize e rode de novo.
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "docs" / "geradores"))
from svg import (AMARELO, C_EXCECAO, C_TIPO, CARTAO, CIANO, MENTA, MUDO, TEXTO, TITULO, VIOLETA, Svg)  # noqa: E402

# pacote: (cor, explicação, [(classe, o que é)], usa)
PACOTES = {
    "auth": (VIOLETA, "login e regras de acesso", [
        ("SecurityConfig", "quem acessa o quê; CSRF; 401 em JSON"),
        ("ServicoLoginExterno", "quem pode entrar; liga GitHub e Google"),
        ("UsuarioOAuth2Service", "login pelo GitHub (/user/emails)"),
        ("UsuarioOidcService", "login pelo Google (email_verified)"),
        ("UsuarioLogado", "lê o id do usuário logado"),
        ("FalhaNoLogin", "para onde voltar se o login falhar"),
    ], ["config", "usuario"]),
    "usuario": (CIANO, "quem usa o Ward", [
        ("Usuario  @Entity", "e-mail, nome, foto"),
        ("LoginExterno  @Entity", "(GITHUB|GOOGLE, id no provedor)"),
        ("Provedor  enum", "GITHUB, GOOGLE"),
        ("UsuarioRepository, LoginExterno…", "consultas"),
        ("EuController", "GET /api/eu"),
    ], ["auth"]),
    "projeto": (MENTA, "projetos e as partes (caixas)", [
        ("Projeto, Parte  @Entity", "o projeto e as caixas, em ordem"),
        ("ServicoProjeto", "dono (404), 10 partes, SSRF ao salvar"),
        ("ProjetoController", "GET/POST/PUT/DELETE /api/projetos"),
        ("ProjetoRepository, ParteRepository", "consultas; partesVigiadas()"),
        ("ProjetoAlterado  record", "evento: avisa a verificação"),
        ("dto/", "ProjetoPedido, PartePedido, …Resposta"),
    ], ["auth", "config", "verificacao"]),
    "verificacao": (AMARELO, "o ciclo a cada minuto", [
        ("ServicoVerificacao", "o ciclo: em paralelo, grava só mudanças"),
        ("RegraDeAlerta, Decisao", "2 falhas = caiu; volta = voltou"),
        ("EstadoAtual, EstadoParte", "status de cada parte, em memória"),
        ("CachePartes, ParteVigiada", "partes com endereço, em memória"),
        ("Verificador, VerificadorHttp", "o GET (10 s, até 3 saltos)"),
        ("ProtecaoSsrf, …Padrao", "bloqueia endereços internos"),
        ("ResultadoVerificacao, StatusParte", "o que uma verificação diz"),
        ("EventoStatus, …Repository", "histórico: só as mudanças"),
        ("ConsultaStatus", "o status que o painel mostra"),
        ("VerificacaoController", "POST /interno/verificar (chave)"),
        ("VerificacaoAgendada, …Config", "a cada minuto (local); beans"),
        ("EnderecoBloqueadoException", "endereço interno"),
    ], ["alerta", "projeto"]),
    "alerta": ("#ff7b72", "canais e envio dos alertas", [
        ("CanalAlerta  @Entity, …Repository", "destino cifrado"),
        ("ServicoCanais, CanaisController", "/api/projetos/{id}/alertas"),
        ("ServicoAlerta", "manda por todos os canais ligados"),
        ("Notificador", "interface: um por tipo de canal"),
        ("NotificadorEmail, NotificadorDiscord", "Resend; webhook com embed"),
        ("TextoAlerta, MensagemAlerta", "o texto, igual nos canais"),
        ("TipoCanal, TipoAlerta  enum", "canal; CAIU/VOLTOU/TESTE"),
        ("FalhaNoEnvio", "o canal recusou (502)"),
        ("dto/", "CanalPedido, CanalResposta"),
    ], ["auth", "config", "cripto", "projeto", "usuario", "verificacao"]),
    "cripto": (C_TIPO, "cifra dos segredos", [
        ("Cifra", "AES-GCM, IV novo a cada cifragem"),
        ("CriptoConfig", "lê WARD_CHAVE_MESTRA"),
    ], []),
    "config": (MUDO, "peças gerais", [
        ("TratadorDeErros", "erros → ProblemDetail (400, 404, 502)"),
        ("NaoEncontradoException", "404"),
        ("RegraVioladaException", "400"),
        ("SpaController", "devolve o index.html (telas)"),
        ("ClienteHttp", "tempo limite das chamadas de saída"),
    ], ["alerta"]),
}

# posições: 3 colunas
POS = {"auth": (40, 170), "usuario": (40, 380), "cripto": (40, 590), "config": (40, 710),
       "projeto": (540, 170), "alerta": (540, 400),
       "verificacao": (1040, 170)}
LARG, LH, CAB = 460, 20, 46

s = Svg(1540)
s.texto(40, 52, "Ward: pacotes e classes do backend", 24, TITULO, "700")
s.texto(40, 80, "Pacote base com.leonycosta.ward, um pacote por funcionalidade. Em cada caixa, as classes e o que cada uma faz;", 13, MUDO)
s.texto(40, 100, "embaixo, os outros pacotes que ela usa. Todo controller → servico → repository → @Entity, como no Pack.", 13, MUDO)
s.texto(40, 130, "Exceções em vermelho; @Entity = tabela do banco; enum e record = tipos de valor.", 12, MUDO)

alturas = {}
for nome, (cor, desc, classes, usa) in PACOTES.items():
    x, y = POS[nome]
    h = CAB + len(classes) * LH + (34 if usa else 14)
    alturas[nome] = h
    s.caixa(x, y, LARG, h, cor, CARTAO, "0.7")
    s.add(f'<path d="M{x} {y + 8} a8 8 0 0 1 8 -8 h{LARG - 16} a8 8 0 0 1 8 8 v{CAB - 12} h-{LARG} z" fill="{cor}" fill-opacity="0.14"/>')
    s.texto(x + 14, y + 20, nome + "/", 15, cor, "700")
    s.texto(x + 14, y + 36, desc, 11, MUDO)
    for i, (classe, oque) in enumerate(classes):
        yy = y + CAB + 16 + i * LH
        cor_classe = C_EXCECAO if ("Exception" in classe or classe == "FalhaNoEnvio") else TEXTO
        s.texto(x + 14, yy, classe, 12, cor_classe, "700")
        s.texto(x + LARG - 14, yy, oque, 11, MUDO, ancora="end")
    if usa:
        s.texto(x + 14, y + h - 12, "usa: " + ", ".join(usa), 11, CIANO)

s.gravar(Path(__file__).resolve().parent.parent / "estrutura-pacotes.svg",
         max(POS[n][1] + alturas[n] for n in PACOTES) + 30)
