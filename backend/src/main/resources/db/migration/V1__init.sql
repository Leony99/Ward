-- Ward's initial schema.
-- Cascading deletes: deleting a project removes its components, status history and alert channels.

-- Who uses Ward. The e-mail (always lowercase) is what links the GitHub and Google logins to the same person.
-- locale: the screen and alert language the person chose ("en" or "pt-BR"); null = detect from the browser.
CREATE TABLE users (
    id         UUID PRIMARY KEY,
    email      VARCHAR(320) NOT NULL UNIQUE,
    name       VARCHAR(200),
    avatar_url VARCHAR(500),
    locale     VARCHAR(10),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Each way a user signs in: (GITHUB, the person's GitHub id), (GOOGLE, the person's Google id).
CREATE TABLE external_login (
    id          UUID PRIMARY KEY,
    user_id     UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    provider    VARCHAR(20)  NOT NULL,
    external_id VARCHAR(100) NOT NULL,
    CONSTRAINT external_login_provider_id_uk UNIQUE (provider, external_id)
);

CREATE TABLE project (
    id          UUID PRIMARY KEY,
    owner_id    UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name        VARCHAR(60)  NOT NULL,
    description VARCHAR(160),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX project_owner_ix ON project (owner_id, created_at);

-- A box on the map. The arrows follow the position (0, 1, 2...). Without a url, the component is "unmonitored".
CREATE TABLE component (
    id             UUID PRIMARY KEY,
    project_id     UUID        NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    name           VARCHAR(60) NOT NULL,
    provider_label VARCHAR(60),
    url            VARCHAR(500),
    position       INT         NOT NULL
);

CREATE INDEX component_project_ix ON component (project_id, position);

-- History: only status CHANGES (went down, came back). A check that changes nothing writes nothing here.
-- url: the address checked at that moment. If the component changes address, the new address does not inherit
-- the old one's outage (on restart, Ward only looks at the events of the current address).
CREATE TABLE status_event (
    id           UUID PRIMARY KEY,
    component_id UUID         NOT NULL REFERENCES component (id) ON DELETE CASCADE,
    url          VARCHAR(500) NOT NULL,
    status       VARCHAR(20)  NOT NULL,
    occurred_at  TIMESTAMPTZ  NOT NULL,
    http_status  INT,
    error        VARCHAR(300),
    latency_ms   BIGINT
);

CREATE INDEX status_event_component_ix ON status_event (component_id, occurred_at DESC);

-- Where the project sends alerts. The target (e-mail or Discord webhook) is encrypted with AES-GCM.
CREATE TABLE alert_channel (
    id               UUID PRIMARY KEY,
    project_id       UUID        NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    type             VARCHAR(20) NOT NULL,
    active           BOOLEAN     NOT NULL DEFAULT false,
    encrypted_target BYTEA,
    CONSTRAINT alert_channel_project_type_uk UNIQUE (project_id, type)
);

-- Login sessions (Spring Session JDBC). Copy of spring-session-jdbc 4.1's schema-postgresql.sql.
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
