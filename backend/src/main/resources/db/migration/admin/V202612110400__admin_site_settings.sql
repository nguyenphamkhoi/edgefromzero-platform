-- ADM-05: site settings. One row per key whose value differs from the default in code (admin.facade.SiteSettingKeys);
-- an empty table means every setting is at its default. Values are validated per key in code, on write and on read.

CREATE TABLE admin.site_settings (
    id         UUID         NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL,
    updated_at TIMESTAMPTZ  NOT NULL,
    created_by VARCHAR(64)  NOT NULL,
    updated_by VARCHAR(64)  NOT NULL,
    version    BIGINT       NOT NULL DEFAULT 0,
    key        VARCHAR(100) NOT NULL,
    value      JSONB        NOT NULL,
    CONSTRAINT site_settings_pkey PRIMARY KEY (id),
    CONSTRAINT site_settings_key_uq UNIQUE (key)
);
