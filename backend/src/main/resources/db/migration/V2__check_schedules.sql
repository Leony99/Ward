-- When each project is checked and when its report goes out (see Schedule and ReportMode).
-- Existing projects get the defaults: every 60 min, report only on changes, São Paulo time.
--   schedule_type    INTERVAL (every interval_minutes, aligned to the clock) or DAILY (the daily_times)
--   interval_minutes 15, 30, 60, 120, 360 or 720; null for DAILY
--   daily_times      1 to 6 times "HH:MM", comma-separated ("06:00,18:00"); null for INTERVAL
--   time_zone        IANA name (e.g. America/Sao_Paulo), taken from the browser when the project is saved
--   report_mode      CHANGES (only when a component goes down or comes back) or ALWAYS (every check)
ALTER TABLE project
    ADD COLUMN schedule_type    VARCHAR(20) NOT NULL DEFAULT 'INTERVAL',
    ADD COLUMN interval_minutes INT                  DEFAULT 60,
    ADD COLUMN daily_times      VARCHAR(40),
    ADD COLUMN time_zone        VARCHAR(60) NOT NULL DEFAULT 'America/Sao_Paulo',
    ADD COLUMN report_mode      VARCHAR(20) NOT NULL DEFAULT 'CHANGES',
    ADD CONSTRAINT project_schedule_type_ck CHECK (schedule_type IN ('INTERVAL', 'DAILY')),
    ADD CONSTRAINT project_report_mode_ck CHECK (report_mode IN ('CHANGES', 'ALWAYS'));
