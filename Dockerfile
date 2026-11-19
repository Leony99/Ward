# Imagem do Ward: as telas (frontend) e a API (backend) num único jar, num único contêiner.
#
#   1. "frontend": Node gera o build das telas (frontend/dist: index.html, .js, .css)
#   2. "backend":  Maven copia esse build para src/main/resources/static e gera o jar do Spring Boot
#   3. final:      só o Java (JRE) e o jar, que já tem as telas dentro
#
# O Spring serve sozinho o que está em static/ (/ → index.html, /assets/... → .js e .css), e o SpaController
# devolve o index.html para as rotas do React (/entrar). Assim, telas e API ficam na mesma origem.
#
# Os arquivos do projeto não mudam: a cópia para static/ acontece só aqui dentro, durante a construção.
# Construir, da raiz do projeto:  docker build -t ward .

# --- Etapa 1: telas ---
FROM node:22-alpine AS frontend
WORKDIR /build

# Primeiro só o package.json e o lock: o Docker guarda esta camada em cache, então as dependências só são
# baixadas de novo quando elas mudam (e não a cada alteração no código)
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund

COPY frontend/ ./
# confere os tipos (tsc) e gera o dist/
RUN npm run build

# --- Etapa 2: backend ---
FROM maven:3.9-eclipse-temurin-21 AS backend
WORKDIR /build

COPY backend/pom.xml .
RUN mvn -q dependency:go-offline

COPY backend/src ./src
COPY --from=frontend /build/dist ./src/main/resources/static
# Os testes não rodam aqui: eles sobem o próprio banco com Docker e rodam no CI
RUN mvn -q package -DskipTests

# --- Etapa 3: rodar ---
# Variante Alpine (Linux mínimo): imagem bem menor, o que importa no registro de imagens do Google Cloud
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

# Não roda como root: se alguém invadir a aplicação, não tem poder sobre o contêiner
RUN addgroup -S ward && adduser -S -G ward ward
USER ward

COPY --from=backend /build/target/*.jar app.jar

EXPOSE 8080
# MaxRAMPercentage: a JVM usa até 75% da memória do contêiner (o resto fica para o próprio Java e o sistema).
# Sem isso, num contêiner de 512 MB o Java pode passar do limite e ser encerrado.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
