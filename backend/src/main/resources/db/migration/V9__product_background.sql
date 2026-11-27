-- Whether a product is background: the app does not depend on it (what the provider creates by itself, like Google's
-- build bucket or the default network). It is still watched, but it never turns a project red (at worst a warning).
ALTER TABLE provider_product
    ADD COLUMN background BOOLEAN NOT NULL DEFAULT FALSE;
