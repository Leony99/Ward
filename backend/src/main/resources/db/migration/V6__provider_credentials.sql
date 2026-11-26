-- A provider connected with a key (e.g. a Google Cloud service account key).
--   credentials  the key, encrypted with AES-GCM (Encryptor; the master key lives outside the database). Never returned.
--   account      whose key it is, shown on screen (e.g. "pack-prod · ward-reader@pack-prod.iam.gserviceaccount.com")
ALTER TABLE project_provider
    ADD COLUMN credentials BYTEA,
    ADD COLUMN account     VARCHAR(200);
