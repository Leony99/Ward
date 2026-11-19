# Ferramentas externas

Ferramentas que o Ward **precisa** para rodar, desenvolver ou colocar em produção, além do Java, do Node e do Maven (que vem junto com o projeto, no `mvnw`). A regra do projeto: nada fica instalado à toa. Cada ferramenta tem o que é, para que serve aqui, como instalar só durante o uso, como usar e como remover.

## Sumário

- [Docker Desktop](#docker-desktop)
- [Google Cloud CLI (gcloud)](#google-cloud-cli-gcloud)
- [Python (só para os diagramas)](#python-só-para-os-diagramas)

## Docker Desktop

**O que é:** roda contêineres no seu computador.

**Para que o Ward precisa:**

- os **testes do backend** sobem um PostgreSQL descartável num contêiner (Testcontainers);
- o **banco do desenvolvimento** roda num contêiner (`backend/docker-compose.yml`, porta 5433);
- montar a **imagem de produção** (`docker build -t ward .`) para testar antes do deploy.

**Instalar:** docker.com/products/docker-desktop. No Windows, usa o WSL 2. Precisa estar **aberto** enquanto você roda os testes ou o banco.

**Usar:**

```bash
cd backend
docker compose up -d db       # liga o banco
docker compose stop           # desliga, mantendo o contêiner e os dados (nunca "down", que apaga o contêiner)
```

**Remover:** Configurações do Windows → Aplicativos → Docker Desktop → Desinstalar. Os dados do banco de desenvolvimento ficam no volume `ward_ward-db-data`, que vai junto.

## Google Cloud CLI (gcloud)

**O que é:** a linha de comando do Google Cloud.

**Para que o Ward precisa:** montar e atualizar a produção, uma vez e quando algo mudar:

- criar os segredos no **Secret Manager** (banco, GitHub, Google, chaves do Ward, Resend);
- fazer o primeiro deploy no **Cloud Run** (`southamerica-east1`, no máximo 1 instância);
- criar o job do **Cloud Scheduler** que chama `POST /interno/verificar` a cada minuto.

Depois disso, os deploys do dia a dia saem pelo CI (GitHub Actions), sem o gcloud no seu computador.

**Instalar só durante o uso:** cloud.google.com/sdk/docs/install. No Windows, baixe o instalador ou, sem instalar, use o **Cloud Shell** (o terminal do próprio console do Google Cloud, no navegador), que já vem com o gcloud.

```bash
gcloud auth login
gcloud config set project SEU_PROJETO
```

**Usar (resumo da produção; o passo a passo completo é feito na etapa de produção):**

```bash
# 1. Segredos (exemplo de um; repita para cada valor do .env de produção)
printf '%s' "valor" | gcloud secrets create WARD_CHAVE_INTERNA --data-file=-

# 2. Deploy a partir do código (usa o Dockerfile da raiz)
gcloud run deploy ward --source . --region southamerica-east1 --max-instances 1 \
  --set-secrets "WARD_CHAVE_INTERNA=WARD_CHAVE_INTERNA:latest,..."

# 3. O verificador a cada minuto
gcloud scheduler jobs create http ward-verificar --location southamerica-east1 \
  --schedule "* * * * *" --http-method POST --uri "https://<url-do-ward>/interno/verificar" \
  --headers "X-Ward-Chave=<a mesma chave do segredo>"
```

**Remover:** Configurações do Windows → Aplicativos → Google Cloud SDK → Desinstalar. Apague também a pasta `%APPDATA%\gcloud`, onde ficam o login e as configurações. Se usou o Cloud Shell, não há nada para remover.

## Python (só para os diagramas)

**O que é:** a linguagem dos geradores dos diagramas `.svg` (`backend/docs/geradores`, `frontend/docs/geradores` e a base comum em `docs/geradores/svg.py`).

**Para que o Ward precisa:** só para **atualizar os diagramas** quando o código mudar. Rodar e testar o Ward não precisa de Python. Os geradores usam só a biblioteca padrão, sem `pip install`.

**Usar (da raiz do projeto):**

```bash
python backend/docs/geradores/gen_fluxo.py
python backend/docs/geradores/gen_rotas.py
python backend/docs/geradores/gen_erd.py
python backend/docs/geradores/gen_estrutura_pastas.py
python backend/docs/geradores/gen_estrutura_pacotes.py
python frontend/docs/geradores/gen_fluxo.py
python frontend/docs/geradores/gen_rotas.py
python frontend/docs/geradores/gen_estrutura_pastas.py
```

**Instalar e remover:** python.org/downloads (marque "Add to PATH"); remover em Configurações do Windows → Aplicativos.
