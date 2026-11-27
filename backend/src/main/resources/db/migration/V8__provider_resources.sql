-- For a provider whose key reaches more than the monitored project (a Cloudflare account holds several sites): the
-- resources the person ticked for this project, one per line as "product:name" (e.g. "workers:pack-loja"). Null for
-- providers that do not choose resources. Not secret.
ALTER TABLE project_provider
    ADD COLUMN resources TEXT;
