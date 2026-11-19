# Gera backend/docs/rotas.svg: cada rota da API, o arquivo que a define, o que faz e de onde vêm os dados.
# Uso (da raiz do projeto): python backend/docs/geradores/gen_rotas.py
# A lista abaixo é escrita à mão a partir dos controllers: se uma rota mudar, atualize e rode de novo.
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "docs" / "geradores"))
from svg import AMARELO, CIANO, ERRO, MENTA, MUDO, TEXTO, TITULO, VIOLETA, Svg, tabela  # noqa: E402

COR_METODO = {"GET": MENTA, "POST": AMARELO, "PUT": CIANO, "DELETE": ERRO}

GRUPOS = [
    ("Login e conta", [
        ("GET", "/oauth2/authorization/{github|google}", "(Spring Security)", "Começa o login: manda para o GitHub ou Google", "não", "—"),
        ("GET", "/login/oauth2/code/{github|google}", "auth/UsuarioOAuth2Service, UsuarioOidcService", "Volta do provedor: cria ou liga o usuário", "não", "usuario, login_externo"),
        ("GET", "/api/eu", "usuario/EuController", "Quem está logado: {id, email, nome, avatarUrl}", "sim", "usuario"),
        ("POST", "/api/sair", "auth/SecurityConfig (logout)", "Encerra a sessão (204)", "sim", "spring_session"),
    ]),
    ("Projetos e partes", [
        ("GET", "/api/projetos", "projeto/ProjetoController", "O painel: projetos, partes e status atual", "sim", "projeto, parte + memória"),
        ("POST", "/api/projetos", "projeto/ProjetoController", "Cria um projeto com as partes (201)", "sim", "projeto, parte"),
        ("PUT", "/api/projetos/{id}", "projeto/ProjetoController", "Substitui nome, descrição e partes", "sim", "projeto, parte"),
        ("DELETE", "/api/projetos/{id}", "projeto/ProjetoController", "Exclui tudo do projeto (204)", "sim", "projeto (cascata)"),
    ]),
    ("Canais de alerta", [
        ("GET", "/api/projetos/{id}/alertas", "alerta/CanaisController", "Os 3 canais, com o destino mascarado", "sim", "canal_alerta"),
        ("PUT", "/api/projetos/{id}/alertas", "alerta/CanaisController", "Liga, desliga e troca destinos (cifrados)", "sim", "canal_alerta"),
        ("POST", "/api/projetos/{id}/alertas/{tipo}/teste", "alerta/CanaisController", "Manda uma mensagem de teste (204, 400, 502)", "sim", "canal_alerta → Resend/Discord"),
    ]),
    ("Verificação e saúde", [
        ("POST", "/interno/verificar", "verificacao/VerificacaoController", "Um ciclo de verificação (Cloud Scheduler)", "chave", "memória; evento_status"),
        ("GET", "/actuator/health/liveness", "(Spring Actuator)", "O Ward está de pé (não consulta o banco)", "não", "—"),
    ]),
    ("Telas", [
        ("GET", "/  e  /entrar  (e /{rota})", "config/SpaController + static/", "Devolve o index.html; o React mostra a tela", "não", "static/ (build do frontend)"),
    ]),
]

COLUNAS = [("MÉTODO", 90), ("CAMINHO", 380), ("ARQUIVO", 400), ("O QUE FAZ", 420), ("LOGIN", 70), ("DADOS", 260)]
W = sum(w for _, w in COLUNAS) + 80

s = Svg(W)
s.texto(40, 52, "Ward: rotas do backend", 24, TITULO, "700")
s.texto(40, 80, "Login: \"sim\" = sessão (sem ela, 401 em JSON) e escritas com o cabeçalho X-XSRF-TOKEN; \"chave\" = cabeçalho X-Ward-Chave.", 13, MUDO)
s.texto(40, 100, "Erros sempre em ProblemDetail ({status, title, detail}). Projeto de outra pessoa responde 404, igual a um que não existe.", 13, MUDO)
y = 136
for nome, rotas in GRUPOS:
    s.texto(40, y, nome, 15, VIOLETA, "700")
    linhas = [list(r) for r in rotas]
    cores = [[COR_METODO[r[0]], TEXTO, MUDO, None, None, MUDO] for r in rotas]
    y += 10 + tabela(s, 40, y + 6, COLUNAS, linhas, cores) + 24
s.gravar(Path(__file__).resolve().parent.parent / "rotas.svg", y + 10)
