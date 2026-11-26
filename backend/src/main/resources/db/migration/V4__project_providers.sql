-- Phase 2: a project's map is made of providers connected to it (the boxes) and the products Ward finds through
-- each provider's API (the rows). The components (hand-made boxes) still exist until V5 removes them.
--   project_provider.provider   the provider's key ("google-cloud"), as the Provider bean declares it
--   project_provider.position   the box order, 0 = top
--   provider_product.product    a stable key chosen by the provider ("cloud-run")
--   provider_product.name       shown as is ("Google Cloud Run")
--   provider_product.resources  the names of its resources, one per line (may be empty)
--   provider_product.position   the row order inside the box, given by the provider
CREATE TABLE project_provider (
    id         UUID PRIMARY KEY,
    project_id UUID        NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    provider   VARCHAR(30) NOT NULL,
    position   INT         NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT project_provider_project_provider_uk UNIQUE (project_id, provider)
);

CREATE INDEX project_provider_project_ix ON project_provider (project_id, position);

CREATE TABLE provider_product (
    id                  UUID PRIMARY KEY,
    project_provider_id UUID        NOT NULL REFERENCES project_provider (id) ON DELETE CASCADE,
    product             VARCHAR(60) NOT NULL,
    name                VARCHAR(80) NOT NULL,
    resources           TEXT        NOT NULL DEFAULT '',
    position            INT         NOT NULL,
    discovered_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT provider_product_connection_product_uk UNIQUE (project_provider_id, product)
);

CREATE INDEX provider_product_connection_ix ON provider_product (project_provider_id, position);
