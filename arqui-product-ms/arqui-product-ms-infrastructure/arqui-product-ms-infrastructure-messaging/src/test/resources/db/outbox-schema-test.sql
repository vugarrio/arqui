-- Esquema MÍNIMO para OutboxRelayIntegrationTest, que NO levanta contexto Spring
-- (monta un PGSimpleDataSource a mano) y por tanto no puede apoyarse en Liquibase.
--
-- El resto de ITs del monorepo ejecutan las migraciones reales (liquibase.md §6.8).
-- Aquí se acota a la única tabla que el relay toca, para que el duplicado sea de una
-- tabla y no del esquema entero. Si cambia la forma de `outbox` en
-- db/changelogs/changelog-0001-schema.xml o changelog-0003-outbox-seq.xml, hay que
-- reflejarlo aquí.

CREATE TABLE outbox (
    seq                  BIGINT      GENERATED ALWAYS AS IDENTITY,  -- orden de publicación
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

CREATE INDEX idx_outbox_pending ON outbox(seq) WHERE published_at IS NULL;
