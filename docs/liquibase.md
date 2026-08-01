# Liquibase en el proyecto Arqui

Liquibase es la herramienta de **migración versionada de esquemas de base de datos**: cada cambio (crear tabla, añadir columna, cargar datos) se describe en un *changeset* inmutable, y Liquibase garantiza que cada BD ejecute exactamente los que le faltan, una sola vez y en orden.

> **Regla de oro del proyecto:** el esquema NUNCA lo crea Hibernate (`ddl-auto` está
> en `validate` o `none`). Liquibase es la única fuente de verdad del esquema.

---

## 1. Dónde está inyectado y configurado

Los seis micros con BD propia usan Liquibase, cada uno ilustrando una variante (todas válidas, ver §6):

### arqui-catalog-ms — changelogs en el módulo de persistencia

| Pieza | Fichero | Qué hace |
|---|---|---|
| Dependencia runtime | `catalog-infrastructure-persistence-jpa/pom.xml` → `spring-boot-starter-liquibase` | Activa la autoconfiguración: Liquibase corre al arrancar la app |
| Changelogs | `catalog-infrastructure-persistence-jpa/src/main/liquibase/` | `db.changelog-master.xml` + `changelog/ddl/` + `changelog/dml/` + `data/*.csv` |
| Empaquetado | mismo `pom.xml`, bloque `<resources>` | Los changelogs se copian al JAR para que Spring los encuentre en runtime |
| Config runtime | `catalog-bootstrap/src/main/resources/application.yaml` → `spring.liquibase.change-log: classpath:db.changelog-master.xml` | Indica el changelog maestro al arrancar |
| Plugin Maven | mismo `pom.xml`, `liquibase-maven-plugin` (fase `prepare-package`, goal `updateSQL`) | Genera `target/liquibase/migration.sql` en **modo offline** (sin BD) usando `liquibase-offline.properties` — útil para revisión por DBAs o despliegues que exigen SQL plano |
| Tests | `src/test/resources/application.yaml` | Liquibase ejecuta el mismo master contra H2 en modo PostgreSQL (`ddl-auto: none`) — los tests validan también las migraciones |

Convención de catalog: changesets **XML estructurado** (`createTable`, `addForeignKeyConstraint`, `loadData`), separación `ddl/` (numerados 001-0xx) y `dml/` (numerados 101-1xx), `labels="ddl"` / `labels="data,dml"`.

### arqui-notification-ms — changelogs en el módulo boot, agregador por entorno

| Pieza | Fichero | Qué hace |
|---|---|---|
| Changelogs | `arqui-notification-ms-boot/src/main/resources/db/changelogs/changelog-0001.xml`, `0002...` | Un fichero por cambio, numeración incremental |
| Agregadores por entorno | `db/changelog-dev.xml`, `changelog-pre.xml`, `changelog-pro.xml` | Cada entorno incluye los changelogs que le aplican |
| Config runtime | `application.yml` → `spring.liquibase.change-log: classpath:db/${LIQUIBASE_CHANGELOG:changelog-dev.xml}` | La variable de entorno `LIQUIBASE_CHANGELOG` selecciona el agregador (dev por defecto) |

Convención de notification: changesets con `<sql dbms="postgresql">` crudo + `<rollback>` explícito.

### arqui-user-ms — changelogs en el módulo JPA, filtrado por `context`

| Pieza | Fichero | Qué hace |
|---|---|---|
| Dependencia runtime | `arqui-user-ms-infrastructure-jpa/pom.xml` → `liquibase-core` | Activa la autoconfiguración de Spring Boot |
| Changelogs | `arqui-user-ms-infrastructure-jpa/src/main/resources/db/changelog/` | `db.changelog-master.xml` + `ddl/` + `dml/` + `data/mock-users.sql` — al estar en `src/main/resources` estándar no necesita trucos de empaquetado en el pom |
| Config runtime | `application.yml` → `spring.liquibase.change-log: classpath:db/changelog/db.changelog-master.xml` | Común a todos los profiles |
| Filtro por entorno | `application-local.yml` → `contexts: local` · `application-cloud.yml` → `contexts: cloud` | Los seeds de desarrollo (admin/user de prueba, 50 mocks) llevan `context="local"` y **nunca llegan a cloud**; los roles van sin context (datos de referencia universales) |
| Tests | `application-test.yml` → `liquibase.enabled: false` | El test usa H2 + `create-drop` y siembra sus datos en `@BeforeEach`; los DML usan SQL específico de PostgreSQL |
| Adopción de BDs legacy | `preConditions onFail="MARK_RAN"` en DDL y seeds | Las BDs creadas en la era `ddl-auto: update` no fallan: el changeset se marca como ejecutado sin tocar nada |

Convención de user-ms: igual que catalog (XML estructurado, `ddl/` numerado 001-0xx, `dml/` 101-1xx) pero con dos añadidos didácticos: **`context` para separar seeds por entorno** y **`preConditions` de adopción** para migrar una BD que ya existía.

> Histórico: user-ms usaba `ddl-auto: update` + `data-postgres.sql` (sin gestión de
> esquema en cloud). Migrado a Liquibase en junio 2026; el `data-postgres.sql` se
> convirtió en los changesets `101`-`103` y fue eliminado.

### arqui-product-ms — changelogs en boot, `context` para seeds (Boot 4.1)

| Pieza | Fichero | Qué hace |
|---|---|---|
| Dependencia runtime | `arqui-product-ms-boot/pom.xml` → `liquibase-core` **+ `spring-boot-liquibase`** | Ver gotcha abajo |
| Changelogs | `arqui-product-ms-boot/src/main/resources/db/changelogs/` | `changelog-0001-schema.xml` (product, price_history, outbox, réplicas masterdata) + `changelog-0002-masterdata-seed.xml` |
| Config runtime | `application.yml` → `spring.liquibase.change-log: classpath:db/changelog.xml` | Agregador único |
| Filtro por entorno | `application-local.yml` → `contexts: local` | Las semillas de réplicas de masterdata solo en local (en cloud llegarán por eventos de catalog-ms) |
| Tests | los ITs de infrastructure usan `schema-test.sql` (espejo del DDL) | infrastructure no puede depender de boot; el espejo está avisado en cabecera |

> **Gotcha Boot 4 (mismo patrón que el del tracing):** las autoconfiguraciones están
> modularizadas — `liquibase-core` solo **no** activa nada; sin el módulo
> `org.springframework.boot:spring-boot-liquibase` en el classpath, `spring.liquibase.*`
> se ignora **en silencio** y el esquema nunca se crea (descubierto en la verificación
> E2E de product-ms: la app arranca perfectamente y falla en la primera query). En
> Boot 3 (user-ms) basta `liquibase-core`.

### arqui-order-ms — mismo patrón que product-ms, 11 tablas + índices parciales

| Pieza | Fichero | Qué hace |
|---|---|---|
| Dependencia runtime | `arqui-order-ms-boot/pom.xml` → `liquibase-core` **+ `spring-boot-liquibase`** | El gotcha ya se conocía de product-ms; aplicado desde el primer commit |
| Changelogs | `arqui-order-ms-boot/src/main/resources/db/changelogs/` | `changelog-0001-schema.xml`: las 11 tablas de `orderdb` (orders, order_line, stock_item, stock_reservation, stock_movement, product_replica, pay_payment_intent, pay_payment_event, outbox, processed_events, md_tax_rate) |
| Índices parciales | mismo changelog | expiración (`WHERE status='PENDING_PAYMENT'`) y "como mucho un intento de pago en vuelo" (`uq_pay_intent_in_flight ... WHERE status IN ('CREATED','SUBMITTED')`, I-12) — ambos exigen `PostgreSQL`, Liquibase los declara con `<sql>` crudo |
| Config runtime | `application.yml` → `spring.liquibase.change-log: classpath:db/changelog.xml` | Agregador único, mismo patrón que product-ms |
| Filtro por entorno | `application-local.yml` → `contexts: local` | Siembra de `md_tax_rate` solo en local |
| Tests | los IT de `boot` (`AbstractIntegrationTest`) arrancan el contexto Spring completo con Liquibase real, no un espejo SQL — a diferencia de product-ms, aquí el DDL de producción se ejercita directamente en cada test |

> **Versión de concurrencia y Liquibase**: las 3 tablas de agregados con `@Version`
> (`orders`, `stock_item`, `pay_payment_intent`) llevan su columna `version BIGINT NOT NULL`
> desde el changelog inicial — no fue necesario un changeset de migración porque el bug de
> optimistic locking (ver [architecture.md](architecture.md#persistencia)) estaba en el
> código de los adapters, no en el esquema.

---

### arqui-billing-ms — 5 tablas, DDL en `<sql>` crudo (fase 4)

| Pieza | Fichero | Qué hace |
|---|---|---|
| Dependencia runtime | `arqui-billing-ms-boot/pom.xml` → `liquibase-core` **+ `spring-boot-liquibase`** | Mismo gotcha de Boot 4 que product/order: sin el segundo, `spring.liquibase.*` se ignora en silencio |
| Changelogs | `arqui-billing-ms-boot/src/main/resources/db/changelogs/` | `changelog-0001-schema.xml`: las 5 tablas de `billingdb` (invoice, invoice_line, invoice_tax_line, invoice_series, processed_events) |
| Estilo del DDL | mismo changelog | `<sql dbms="postgresql">` crudo en lugar de `<createTable>` — el esquema usa tipos y restricciones propios de Postgres y el SQL literal se lee mejor que su equivalente en XML |
| Config runtime | `application.yml` → `spring.liquibase.change-log: classpath:db/changelog.xml` | Agregador único, mismo patrón que product/order. **Sin `contexts`**: billing no siembra datos de demo |
| Tests | los IT de `boot` arrancan el contexto Spring completo con Liquibase real (patrón de order-ms) | El DDL de producción se ejercita en cada test |

> **Sin `@Version` a propósito**: `Invoice` es un agregado *insert-only* (una factura emitida
> no se modifica, I-3), así que no hay escrituras concurrentes que proteger y ninguna tabla
> lleva columna `version`. `order_id`/`user_id` son referencias **lógicas sin FK real**: viven
> en `orderdb`/`userdb` y database-per-service prohíbe la FK física.

---

## 2. Cómo y cuándo se ejecuta

### En el arranque de la aplicación (modo principal)

```
Arranque Spring Boot
   │
   ▼
Liquibase lee el changelog maestro del classpath
   │
   ▼
Consulta la tabla DATABASECHANGELOG en la BD
   │   (registro de qué changesets ya se aplicaron, con checksum)
   ▼
Ejecuta SOLO los changesets pendientes, en orden
   │   (bloqueo via tabla DATABASECHANGELOGLOCK para evitar
   │    ejecuciones concurrentes si arrancan varias réplicas)
   ▼
Hibernate arranca con ddl-auto: validate
       (verifica que las @Entity encajan con el esquema → si no, falla rápido)
```

**Cuándo:** en CADA arranque. Si no hay changesets pendientes, no hace nada (coste ~ms). No hay que "acordarse de migrar": desplegar la app ES migrar.

Las dos tablas `DATABASECHANGELOG*` las crea Liquibase automáticamente la primera vez. No se tocan a mano jamás.

### En build (solo catalog): generación de SQL para revisión

```bash
cd arqui-catalog-ms
mvn -pl catalog-infrastructure/catalog-infrastructure-persistence-jpa prepare-package -DskipTests
# → catalog-infrastructure/catalog-infrastructure-persistence-jpa/target/liquibase/migration.sql
```

Genera el SQL completo **sin conectarse a ninguna BD** (modo `offline:postgresql`). Es el artefacto que se entrega cuando un DBA debe aprobar el cambio antes de producción.

### En tests (catalog)

Los tests de integración (`@DataJpaTest` / Testcontainers) ejecutan el mismo `db.changelog-master.xml`. Esto significa que **una migración rota rompe la build**, que es exactamente donde quieres enterarte.

---

## 3. Cómo ejecutarlo en el día a día

| Escenario | Comando |
|---|---|
| BD local limpia + migraciones | `cd docker && docker compose up -d` y arrancar el micro desde el IDE — Liquibase migra al arrancar |
| Micro containerizado | `docker compose --profile catalog up -d` (ídem: migra al arrancar el contenedor) |
| Reset total de la BD | `docker compose down -v && docker compose up -d` + arrancar el micro |
| Ver SQL que se aplicaría (catalog) | `mvn -pl catalog-infrastructure/catalog-infrastructure-persistence-jpa liquibase:updateSQL` |
| Desactivar temporalmente (catalog) | variable de entorno `LIQUIBASE_ENABLED=false` |
| Cambiar de entorno (notification) | `LIQUIBASE_CHANGELOG=changelog-pro.xml` |

---

## 4. Recetario: cambios de columnas

Los ejemplos siguen la convención XML de catalog. **Cada cambio = un changeset nuevo en un fichero nuevo** (p. ej. `changelog/ddl/006-ddl-add-pais-iso3.xml`), que se registra al final del `db.changelog-master.xml`. **NUNCA se edita un changeset ya aplicado** (ver §6).

### 4.1 Añadir una columna

```xml
<changeSet id="006-add-pais-iso3" author="vugarrio" labels="ddl">
    <comment>Código ISO 3166-1 alpha-3 para integraciones externas</comment>

    <addColumn tableName="PAIS">
        <!-- Nullable al nacer: la tabla ya tiene datos.
             Se rellena en un changeset DML posterior y entonces
             se añade la NOT NULL en un tercer changeset. -->
        <column name="ISO3" type="VARCHAR(3)"/>
    </addColumn>

    <rollback>
        <dropColumn tableName="PAIS" columnName="ISO3"/>
    </rollback>
</changeSet>
```

> Si la columna debe ser `NOT NULL` sobre una tabla con datos: 1) añadir nullable,
> 2) rellenar datos, 3) `addNotNullConstraint`. Tres changesets. Hacerlo en uno
> falla contra la BD real aunque funcione en una BD vacía de desarrollo.

### 4.2 Quitar una columna

```xml
<changeSet id="007-drop-pais-prefijo-tlf" author="vugarrio" labels="ddl">
    <comment>Columna sin uso desde la migración al servicio de telefonía</comment>

    <!-- Guard: no fallar si otra rama ya la eliminó -->
    <preConditions onFail="MARK_RAN">
        <columnExists tableName="PAIS" columnName="PREFIJO_TLF"/>
    </preConditions>

    <dropColumn tableName="PAIS" columnName="PREFIJO_TLF"/>

    <!-- Un drop destruye datos: el rollback solo puede restaurar la
         estructura. Si los datos importan, exportarlos ANTES en un
         changeset previo o aceptar explícitamente la pérdida. -->
    <rollback>
        <addColumn tableName="PAIS">
            <column name="PREFIJO_TLF" type="VARCHAR(5)"/>
        </addColumn>
    </rollback>
</changeSet>
```

⚠️ **Antes de eliminar:** la columna debe llevar al menos un despliegue completo sin que ningún código la lea o escriba (búsqueda en `@Entity`, queries nativas y consumidores externos). Eliminar columna y código en el mismo despliegue rompe el rolling update (las réplicas viejas siguen leyéndola).

### 4.3 Renombrar una columna — NUNCA en un paso (expand/contract)

`renameColumn` directo rompe el despliegue rolling: durante unos minutos conviven réplicas viejas (que leen `DENOMINACION`) y nuevas (que leen `NOMBRE`). El patrón profesional es **expand → migrate → contract**, en despliegues separados:

```xml
<!-- DESPLIEGUE 1 (expand): nueva columna + doble sincronización -->
<changeSet id="008-rename-denominacion-expand" author="vugarrio" labels="ddl">
    <addColumn tableName="PROVINCIA">
        <column name="NOMBRE" type="VARCHAR(50)"/>
    </addColumn>
    <sql>UPDATE PROVINCIA SET NOMBRE = DENOMINACION;</sql>
    <!-- Trigger temporal: las réplicas viejas escriben DENOMINACION,
         el trigger replica a NOMBRE hasta que termina la transición -->
    <sql splitStatements="false">
        CREATE OR REPLACE FUNCTION sync_provincia_nombre() RETURNS trigger AS $$
        BEGIN NEW.NOMBRE := NEW.DENOMINACION; RETURN NEW; END;
        $$ LANGUAGE plpgsql;
        CREATE TRIGGER trg_sync_nombre BEFORE INSERT OR UPDATE ON PROVINCIA
        FOR EACH ROW EXECUTE FUNCTION sync_provincia_nombre();
    </sql>
    <rollback>
        <sql>DROP TRIGGER IF EXISTS trg_sync_nombre ON PROVINCIA;
             DROP FUNCTION IF EXISTS sync_provincia_nombre();</sql>
        <dropColumn tableName="PROVINCIA" columnName="NOMBRE"/>
    </rollback>
</changeSet>

<!-- ... la app se actualiza para leer/escribir NOMBRE y se despliega ... -->

<!-- DESPLIEGUE 2 (contract): eliminar columna vieja y trigger -->
<changeSet id="009-rename-denominacion-contract" author="vugarrio" labels="ddl">
    <sql>DROP TRIGGER IF EXISTS trg_sync_nombre ON PROVINCIA;
         DROP FUNCTION IF EXISTS sync_provincia_nombre();</sql>
    <dropColumn tableName="PROVINCIA" columnName="DENOMINACION"/>
</changeSet>
```

> Para este workspace (entorno local, sin rolling deploys) un `renameColumn`
> simple sirve. Pero documenta el patrón completo porque es la diferencia entre
> local y producción real.

---

## 5. Recetario: registros (datos)

### 5.1 Añadir registros

Pocos registros → `insert` explícito:

```xml
<changeSet id="106-add-pais-andorra" author="vugarrio" labels="data,dml">
    <insert tableName="PAIS">
        <column name="ID" value="AD"/>
        <column name="DENOMINACION" value="Andorra"/>
    </insert>
    <rollback>
        <delete tableName="PAIS">
            <where>ID = 'AD'</where>
        </delete>
    </rollback>
</changeSet>
```

Volumen grande → `loadData` desde CSV (es como catalog carga las ~8000 localidades):

```xml
<changeSet id="107-load-nuevas-localidades" author="vugarrio" labels="data,dml">
    <loadData file="./data/localidades-2026.csv"
              tableName="LOCALIDAD"
              separator="," quotchar="&quot;" encoding="UTF-8">
        <column name="ID" type="STRING"/>
        <column name="DENOMINACION" type="STRING"/>
        <column name="PROVINCIA_ID" type="STRING"/>
    </loadData>
    <rollback>
        <delete tableName="LOCALIDAD">
            <where>ID LIKE '2026%'</where>
        </delete>
    </rollback>
</changeSet>
```

### 5.2 Quitar / modificar registros

```xml
<changeSet id="108-remove-tipo-via-obsoleto" author="vugarrio" labels="data,dml">
    <comment>El tipo de vía 'XX' nunca fue oficial del INE</comment>

    <preConditions onFail="MARK_RAN">
        <sqlCheck expectedResult="0">
            SELECT COUNT(*) FROM LOCALIDAD WHERE TIPO_VIA_ID = 'XX'
        </sqlCheck>
    </preConditions>

    <delete tableName="TIPO_VIA">
        <where>ID = 'XX'</where>
    </delete>

    <rollback>
        <insert tableName="TIPO_VIA">
            <column name="ID" value="XX"/>
            <column name="CLAVE" value="XX"/>
            <column name="DENOMINACION" value="Obsoleto"/>
        </insert>
    </rollback>
</changeSet>
```

La `preCondition` con `sqlCheck` protege la integridad referencial: si alguien creó localidades con ese tipo de vía, el changeset se marca como ejecutado sin borrar nada (`MARK_RAN`) en lugar de reventar el arranque.

---

## 6. Buenas prácticas (las reglas de la casa)

1. **Un changeset aplicado es INMUTABLE.** Liquibase guarda el checksum MD5 de cada changeset en `DATABASECHANGELOG`; si editas uno ya ejecutado, el siguiente arranque falla con `ValidationFailedException` en TODOS los entornos donde ya corrió. ¿Te equivocaste? Nuevo changeset que corrija al anterior.

2. **Todo changeset lleva `<rollback>`.** Catalog y notification ya lo hacen — mantenlo. Sin rollback no hay vuelta atrás automatizable (`liquibase rollback-count 1`) y el plan de marcha atrás de un despliegue se convierte en "SQL a mano a las 3 de la mañana".

3. **Un changeset = un cambio atómico.** PostgreSQL soporta DDL transaccional, pero Liquibase marca el progreso por changeset: si metes 5 cambios en uno y falla el 4º, el estado intermedio es más difícil de razonar. Tabla + sus constraints + sus índices sí pueden ir juntos (como hace `002-create-provincia`); tabla A y tabla B no relacionadas, no.

4. **`id` descriptivo + `author` real.** `id="006-add-pais-iso3" author="vugarrio"`, no `id="6" author="liquibase"`. El log de `DATABASECHANGELOG` es la historia forense de tu esquema: que se lea.

5. **`ddl-auto: validate` siempre que haya Liquibase.** Es el cinturón de seguridad: si una `@Entity` y el esquema divergen, la app no arranca. `update` + Liquibase juntos es la receta para esquemas fantasma que ninguna migración documenta.

6. **DDL y DML separados, con `labels`/`context`.** Catalog separa `ddl/` de `dml/` y etiqueta los changesets. User-ms va un paso más allá: sus seeds de desarrollo llevan `context="local"` y cada profile fija `spring.liquibase.contexts`, de modo que los usuarios de prueba **no pueden** llegar a cloud. Notification logra lo mismo con agregadores por entorno (`changelog-dev/pre/pro.xml`). **Los tres patrones son válidos; no los mezcles dentro de un mismo micro.** Ojo: `contexts` vacío significa "ejecutar TODO" — por eso cada profile debe declararlo.

7. **`preConditions` en todo lo destructivo.** `columnExists`, `tableExists`, `sqlCheck` antes de drops y deletes. Convierte fallos crípticos en no-ops controlados (`MARK_RAN`) o errores claros (`HALT`).

8. **Las migraciones se prueban en CI.** Catalog ya lo tiene gratis: sus tests de integración ejecutan el master completo. Si añades un changeset roto, la build muere antes que la BD de nadie.

9. **`tag` por release.** Tras cada versión desplegada: `liquibase tag v1.2.0`. Habilita `rollback v1.1.0` como operación de un comando. Barato hoy, oro en el incidente.

10. **El SQL generado (`migration.sql`) es un artefacto de revisión, no de ejecución manual.** Si un entorno exige ejecutar SQL a mano (DBAs), que sea ese fichero generado por `updateSQL` — nunca SQL escrito aparte, porque entonces `DATABASECHANGELOG` deja de reflejar la realidad. Para ese flujo existe también `liquibase changelog-sync` (marca como aplicado sin ejecutar).

### Deuda pendiente detectada

| Micro | Acción recomendada |
|---|---|
| **arqui-notification-ms** | Valorar migrar los `<sql>` crudos a cambios estructurados XML donde sea posible: el XML estructurado da rollback automático para muchos cambios y es agnóstico de BD |
| **arqui-user-ms** | Los tests usan H2 con Liquibase desactivado: las migraciones no se validan en CI. Mejora: test de integración con Testcontainers (PostgreSQL real) que ejecute el master completo, como hace catalog |

> ~~arqui-user-ms sin Liquibase~~ — **Resuelto en junio 2026**: migrado con DDL
> estructurado, seeds por `context` y `preConditions` de adopción. Verificado:
> migración en BD limpia (4 changesets, 110 filas), idempotencia en segundo
> arranque (0 changesets), `ddl-auto: validate` pasando y login funcional con
> los usuarios sembrados.
