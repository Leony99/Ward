# Gera backend/docs/estrutura-pastas.svg: as pastas do backend e o que fica em cada uma.
# Uso (da raiz do projeto): python backend/docs/geradores/gen_estrutura_pastas.py
# A lista abaixo é escrita à mão a partir do projeto: se a estrutura mudar, atualize e rode de novo.
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "docs" / "geradores"))
from svg import AMARELO, CIANO, MENTA, VIOLETA, arvore  # noqa: E402

P, J, R, T, D = CIANO, "#79c0ff", AMARELO, MENTA, VIOLETA   # cores: raiz, código, recursos, testes, docs

ITENS = [
    (0, "backend/", "API, login, verificação e alertas (Java 21 + Spring Boot 4.1)", P),
    (1, "pom.xml", "dependências e plugins do Maven", P),
    (1, ".env.example", "modelo do .env (o .env de verdade fica só no seu PC)", P),
    (1, "docker-compose.yml", "o PostgreSQL do desenvolvimento, na porta 5433", P),
    (1, "README.md", "como rodar, rotas, pacotes, banco e testes", P),
    (1, "docs/", "diagramas .svg e os geradores Python que os criam", D),
    (1, "src/main/java/com/leonycosta/ward/", "o código (um pacote por funcionalidade)", J),
    (2, "WardApplication.java", "o ponto de partida do Spring Boot", J),
    (2, "auth/", "login com GitHub e Google, quem pode entrar, regras de acesso (SecurityConfig)", J),
    (2, "usuario/", "Usuario, LoginExterno e GET /api/eu", J),
    (2, "projeto/", "projetos e partes: CRUD, dono, limite de 10 partes, evento ProjetoAlterado", J),
    (2, "verificacao/", "o ciclo a cada minuto: verificador HTTP, proteção SSRF, regra de alerta, estado em memória", J),
    (2, "alerta/", "canais por projeto e os notificadores (e-mail pelo Resend, Discord)", J),
    (2, "cripto/", "Cifra (AES-GCM) para os destinos dos alertas", J),
    (2, "config/", "erros (ProblemDetail), SpaController (devolve as telas), ClienteHttp (tempo limite)", J),
    (1, "src/main/resources/", "configuração e banco", R),
    (2, "application.properties", "configuração comentada; os segredos vêm do .env ou do Cloud Run", R),
    (2, "application-local.properties", "perfil local: cookie sem https e verificação automática a cada minuto", R),
    (2, "db/migration/V1__inicial.sql", "as tabelas (Flyway)", R),
    (2, "META-INF/additional-spring-…json", "descrição das propriedades ward.* para o editor", R),
    (2, "static/", "vazia no projeto; o Dockerfile coloca o build das telas aqui", R),
    (1, "src/test/java/com/leonycosta/ward/", "testes: um arquivo por comportamento", T),
    (2, "support/", "IntegrationTest (base), Resposta, TestcontainersConfig (PostgreSQL no Docker)", T),
    (2, "auth/ projeto/ alerta/ …", "os testes ficam no mesmo pacote do código que testam", T),
    (1, "src/test/resources/static/", "um index.html de mentira para testar o SpaController", T),
]

arvore("Ward: estrutura de pastas do backend",
       "Pacotes por funcionalidade: tudo de projetos fica em projeto/, tudo da verificação em verificacao/, e assim por diante.",
       ITENS, Path(__file__).resolve().parent.parent / "estrutura-pastas.svg")
