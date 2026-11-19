-- Esquema inicial do Ward.
-- Exclusões em cascata: excluir um projeto apaga as partes, o histórico de status e os canais de alerta dele.

-- Quem usa o Ward. O e-mail (sempre em minúsculas) é o que liga os logins do GitHub e do Google à mesma pessoa.
CREATE TABLE usuario (
    id         UUID PRIMARY KEY,
    email      VARCHAR(320) NOT NULL UNIQUE,
    nome       VARCHAR(200),
    avatar_url VARCHAR(500),
    criado_em  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Cada forma de entrar de um usuário: (GITHUB, id da pessoa no GitHub), (GOOGLE, id da pessoa no Google).
CREATE TABLE login_externo (
    id         UUID PRIMARY KEY,
    usuario_id UUID        NOT NULL REFERENCES usuario (id) ON DELETE CASCADE,
    provedor   VARCHAR(20)  NOT NULL,
    id_externo VARCHAR(100) NOT NULL,
    CONSTRAINT login_externo_provedor_id_uk UNIQUE (provedor, id_externo)
);

CREATE TABLE projeto (
    id            UUID PRIMARY KEY,
    usuario_id    UUID         NOT NULL REFERENCES usuario (id) ON DELETE CASCADE,
    nome          VARCHAR(60)  NOT NULL,
    descricao     VARCHAR(160),
    criado_em     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    atualizado_em TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX projeto_usuario_ix ON projeto (usuario_id, criado_em);

-- Uma caixa do mapa. As setas seguem a posição (0, 1, 2...). Sem url, a parte fica "sem verificação".
CREATE TABLE parte (
    id              UUID PRIMARY KEY,
    projeto_id      UUID        NOT NULL REFERENCES projeto (id) ON DELETE CASCADE,
    nome            VARCHAR(60)  NOT NULL,
    provedor_rotulo VARCHAR(60),
    url             VARCHAR(500),
    posicao         INT          NOT NULL
);

CREATE INDEX parte_projeto_ix ON parte (projeto_id, posicao);

-- Histórico: só as MUDANÇAS de status (caiu, voltou). Uma verificação que não muda nada não grava aqui.
-- url: o endereço verificado naquele momento. Se a parte trocar de endereço, o endereço novo não herda a
-- queda do antigo (ao religar, o Ward só olha os eventos do endereço atual).
CREATE TABLE evento_status (
    id          UUID PRIMARY KEY,
    parte_id    UUID        NOT NULL REFERENCES parte (id) ON DELETE CASCADE,
    url         VARCHAR(500) NOT NULL,
    status      VARCHAR(20)  NOT NULL,
    ocorrido_em TIMESTAMPTZ  NOT NULL,
    codigo_http INT,
    erro        VARCHAR(300),
    latencia_ms BIGINT
);

CREATE INDEX evento_status_parte_ix ON evento_status (parte_id, ocorrido_em DESC);

-- Por onde o projeto avisa. O destino (e-mail ou webhook do Discord) fica cifrado com AES-GCM.
CREATE TABLE canal_alerta (
    id              UUID PRIMARY KEY,
    projeto_id      UUID       NOT NULL REFERENCES projeto (id) ON DELETE CASCADE,
    tipo            VARCHAR(20) NOT NULL,
    ativo           BOOLEAN     NOT NULL DEFAULT false,
    destino_cifrado BYTEA,
    CONSTRAINT canal_alerta_projeto_tipo_uk UNIQUE (projeto_id, tipo)
);

-- Sessões de login (Spring Session JDBC). Cópia do schema-postgresql.sql do spring-session-jdbc 4.1.
CREATE TABLE SPRING_SESSION (
    PRIMARY_ID            CHAR(36) NOT NULL,
    SESSION_ID            CHAR(36) NOT NULL,
    CREATION_TIME         BIGINT   NOT NULL,
    LAST_ACCESS_TIME      BIGINT   NOT NULL,
    MAX_INACTIVE_INTERVAL INT      NOT NULL,
    EXPIRY_TIME           BIGINT   NOT NULL,
    PRINCIPAL_NAME        VARCHAR(100),
    CONSTRAINT SPRING_SESSION_PK PRIMARY KEY (PRIMARY_ID)
);

CREATE UNIQUE INDEX SPRING_SESSION_IX1 ON SPRING_SESSION (SESSION_ID);
CREATE INDEX SPRING_SESSION_IX2 ON SPRING_SESSION (EXPIRY_TIME);
CREATE INDEX SPRING_SESSION_IX3 ON SPRING_SESSION (PRINCIPAL_NAME);

CREATE TABLE SPRING_SESSION_ATTRIBUTES (
    SESSION_PRIMARY_ID CHAR(36)     NOT NULL,
    ATTRIBUTE_NAME     VARCHAR(200) NOT NULL,
    ATTRIBUTE_BYTES    BYTEA        NOT NULL,
    CONSTRAINT SPRING_SESSION_ATTRIBUTES_PK PRIMARY KEY (SESSION_PRIMARY_ID, ATTRIBUTE_NAME),
    CONSTRAINT SPRING_SESSION_ATTRIBUTES_FK FOREIGN KEY (SESSION_PRIMARY_ID) REFERENCES SPRING_SESSION (PRIMARY_ID) ON DELETE CASCADE
);
