-- NTF-03: email templates, rendered by the Thymeleaf engine alone (ADR 0011). Seeded by V202612070121 (Java).

CREATE TABLE notification.email_templates (
    id         UUID         NOT NULL,
    code       VARCHAR(64)  NOT NULL,
    subject    VARCHAR(200) NOT NULL,
    body_html  TEXT         NOT NULL,
    body_text  TEXT         NOT NULL,
    variables  JSONB        NOT NULL,
    version    BIGINT       NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ  NOT NULL,
    updated_at TIMESTAMPTZ  NOT NULL,
    created_by VARCHAR(64)  NOT NULL,
    updated_by VARCHAR(64)  NOT NULL,
    CONSTRAINT email_templates_pk PRIMARY KEY (id),
    CONSTRAINT email_templates_code_uq UNIQUE (code)
);
