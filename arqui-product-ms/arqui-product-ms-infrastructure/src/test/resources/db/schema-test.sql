-- Espejo del DDL de Liquibase (boot: db/changelogs/changelog-0001-schema.xml) para los
-- tests de integración de infrastructure (el módulo no puede depender de boot: sería un
-- ciclo). Si cambia el esquema en Liquibase, cambia AQUÍ también.
-- Incluye una semilla mínima de masterdata para probar I-6.

CREATE TABLE product (
    id                     UUID PRIMARY KEY,
    sku                    VARCHAR(40)   NOT NULL,
    nombre                 VARCHAR(255)  NOT NULL,
    descripcion            TEXT,
    tipo                   VARCHAR(10)   NOT NULL,
    estado                 VARCHAR(15)   NOT NULL,
    categoria_id           VARCHAR(64)   NOT NULL,
    marca_id               VARCHAR(64)   NOT NULL,
    tipo_iva_id            VARCHAR(64)   NOT NULL,
    imagen_principal_url   VARCHAR(1024),
    digital_asset_ref      VARCHAR(1024),
    precio_vigente_importe NUMERIC(12,2) NOT NULL,
    precio_vigente_moneda  CHAR(3)       NOT NULL,
    publicado_en           TIMESTAMPTZ,
    descatalogado_en       TIMESTAMPTZ,
    motivo_descatalogacion TEXT,
    version                BIGINT        NOT NULL,
    created_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uq_product_sku UNIQUE (sku)
);

CREATE INDEX idx_product_estado    ON product(estado);
CREATE INDEX idx_product_categoria ON product(categoria_id);

CREATE TABLE product_price_history (
    product_id    UUID          NOT NULL REFERENCES product(id) ON DELETE CASCADE,
    seq           INT           NOT NULL,
    importe       NUMERIC(12,2) NOT NULL,
    moneda        CHAR(3)       NOT NULL,
    vigente_desde TIMESTAMPTZ   NOT NULL,
    vigente_hasta TIMESTAMPTZ,
    motivo        TEXT          NOT NULL,
    cambiado_por  VARCHAR(255)  NOT NULL,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    PRIMARY KEY (product_id, seq)
);

CREATE TABLE md_categoria (
    id             VARCHAR(64)  PRIMARY KEY,
    nombre         VARCHAR(255) NOT NULL,
    activo         BOOLEAN      NOT NULL DEFAULT true,
    actualizado_en TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE md_marca (
    id             VARCHAR(64)  PRIMARY KEY,
    nombre         VARCHAR(255) NOT NULL,
    activo         BOOLEAN      NOT NULL DEFAULT true,
    actualizado_en TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE md_tipo_iva (
    id             VARCHAR(64)  PRIMARY KEY,
    nombre         VARCHAR(255) NOT NULL,
    porcentaje     NUMERIC(5,2) NOT NULL,
    activo         BOOLEAN      NOT NULL DEFAULT true,
    actualizado_en TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE outbox (
    id                   UUID        PRIMARY KEY,
    aggregate_type       VARCHAR(30) NOT NULL,
    aggregate_id         UUID        NOT NULL,
    event_type           VARCHAR(40) NOT NULL,
    event_schema_version INT         NOT NULL,
    payload              JSONB       NOT NULL,
    occurred_on          TIMESTAMPTZ NOT NULL,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at         TIMESTAMPTZ
);

CREATE INDEX idx_outbox_pending ON outbox(id) WHERE published_at IS NULL;

-- Semilla mínima de masterdata (los tests de I-6 juegan con refs conocidas/desconocidas)
INSERT INTO md_categoria (id, nombre) VALUES ('cat-001', 'Periféricos'), ('cat-002', 'Audio');
INSERT INTO md_marca (id, nombre) VALUES ('brand-001', 'KeyTron');
INSERT INTO md_tipo_iva (id, nombre, porcentaje) VALUES ('iva-general', 'IVA general', 21.00);
