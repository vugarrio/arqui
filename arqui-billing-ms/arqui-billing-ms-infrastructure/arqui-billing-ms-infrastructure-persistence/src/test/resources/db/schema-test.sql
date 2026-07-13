-- Espejo del DDL de Liquibase (boot: db/changelogs/changelog-0001-schema.xml) para los
-- tests de integración de infrastructure (el módulo no puede depender de boot: sería un
-- ciclo). Si cambia el esquema en Liquibase, cambia AQUÍ también.

CREATE TABLE invoice (
    id                UUID          PRIMARY KEY,
    series            VARCHAR(10)   NOT NULL,
    number            BIGINT        NOT NULL,
    order_id          UUID          NOT NULL,
    user_id           UUID          NOT NULL,
    issued_at         TIMESTAMPTZ   NOT NULL,
    paid_at           TIMESTAMPTZ   NOT NULL,
    currency          CHAR(3)       NOT NULL,
    total             NUMERIC(12,2) NOT NULL,
    tax_total         NUMERIC(12,2) NOT NULL,
    discount_code     VARCHAR(40),
    discount_type     VARCHAR(20),
    discount_value    NUMERIC(12,2),
    discount_amount   NUMERIC(12,2),
    seller_legal_name VARCHAR(255)  NOT NULL,
    seller_tax_id     VARCHAR(20)   NOT NULL,
    seller_address    VARCHAR(512)  NOT NULL,
    CONSTRAINT uq_invoice_order  UNIQUE (order_id),
    CONSTRAINT uq_invoice_number UNIQUE (series, number)
);

CREATE INDEX idx_invoice_user   ON invoice(user_id);
CREATE INDEX idx_invoice_issued ON invoice(issued_at DESC);

CREATE TABLE invoice_line (
    invoice_id UUID          NOT NULL REFERENCES invoice(id) ON DELETE CASCADE,
    line_no    INT           NOT NULL,
    product_id UUID          NOT NULL,
    sku        VARCHAR(40)   NOT NULL,
    name       VARCHAR(255)  NOT NULL,
    quantity   INT           NOT NULL,
    unit_price NUMERIC(12,2) NOT NULL,
    PRIMARY KEY (invoice_id, line_no)
);

CREATE TABLE invoice_tax_line (
    invoice_id UUID          NOT NULL REFERENCES invoice(id) ON DELETE CASCADE,
    rate_pct   NUMERIC(5,2)  NOT NULL,
    base       NUMERIC(12,2) NOT NULL,
    tax        NUMERIC(12,2) NOT NULL,
    PRIMARY KEY (invoice_id, rate_pct)
);

CREATE TABLE invoice_series (
    series      VARCHAR(10) PRIMARY KEY,
    last_number BIGINT      NOT NULL
);

CREATE TABLE processed_events (
    event_id     UUID        PRIMARY KEY,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
