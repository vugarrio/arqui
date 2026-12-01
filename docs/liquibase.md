# Liquibase en el proyecto Arqui

Liquibase es la herramienta de **migración versionada de esquemas de base de datos**: cada cambio (crear tabla, añadir columna, cargar datos) se describe en un *changeset* inmutable, y Liquibase garantiza que cada BD ejecute exactamente los que le faltan, una sola vez y en orden.

> **Regla de oro del proyecto:** el esquema NUNCA lo crea Hibernate (`ddl-auto` está
> en `validate` o `none`). Liquibase es la única fuente de verdad del esquema.

---

## 1. Dónde está inyectado y configurado

> **La convención (decisión PO 2026-08-10)** — antes esta sección decía que las variantes de cada
> micro eran "todas válidas". Ya no: hay **una** forma, fijada en
> [hexagonal-microservices-conventions.md §9.2](hexagonal-microservices-conventions.md#92-migraciones-el-esquema-es-del-adaptador-la-activación-es-de-bootstrap).
>
> | Pieza | Dónde |
> |---|---|
> | Changelogs | `<micro>-infrastructure-persistence-jdbc/src/main/resources/db/` |
> | Dependencia | el mismo módulo, **`spring-boot-starter-liquibase`** (nunca `liquibase-core` solo) |
> | Activación (`spring.liquibase.*`) | `<micro>-bootstrap/src/main/resources/application*.yml` |
> | Separación por entorno | **`contexts` declarado en CADA profile**, nunca agregadores por entorno |
>
> **Un solo `db.changelog-master.xml` para todos los entornos**: el esquema no varía entre local,
> pre y producción — ese es el sentido de las migraciones. Lo que varía son los **datos**, y eso
> se filtra con `context="local"` en el changeset. Tres agregadores paralelos
> (`changelog-dev/pre/pro.xml`) son tres ficheros que hay que sincronizar a mano y un entorno
> divergente en cuanto alguien olvide uno; notification-ms los tuvo hasta 2026-08-10, idénticos
> entre sí.
>
> **`contexts` se declara aunque hoy no filtre nada**: vacío significa *ejecutar TODO*, así que
> sin él la primera semilla `context="local"` que alguien añada acaba en producción (§6.6).
>
> **La cumplen product-ms, order-ms, billing-ms y notification-ms** desde 2026-08-10. Fuera:
> **user-ms**, cuyo layout ya es correcto pero declara `liquibase-core` porque va en Boot 3.5, y
> ahí el starter no existe ni hace falta; y **catalog-ms**, que es externo y no se toca — su
> `src/main/liquibase/` obliga además a un bloque `<resources>` en el pom que la ruta estándar no
> necesita.
>
> Lo de abajo describe **el estado de cada micro**, ya no un catálogo de alternativas.

### arqui-catalog-ms — changelogs en el módulo de persistencia

> catalog-ms no está en este repo (proyecto de terceros, solo en local): esta sección y las
> demás que lo citan describen esa copia local.

| Pieza | Fichero | Qué hace |
|---|---|---|
| Dependencia runtime | `catalog-infrastructure-persistence-jpa/pom.xml` → `spring-boot-starter-liquibase` | Activa la autoconfiguración: Liquibase corre al arrancar la app |
| Changelogs | `catalog-infrastructure-persistence-jpa/src/main/liquibase/` | `db.changelog-master.xml` + `changelog/ddl/` + `changelog/dml/` + `data/*.csv` |
| Empaquetado | mismo `pom.xml`, bloque `<resources>` | Los changelogs se copian al JAR para que Spring los encuentre en runtime |
| Config runtime | `catalog-bootstrap/src/main/resources/application.yaml` → `spring.liquibase.change-log: classpath:db.changelog-master.xml` | Indica el changelog maestro al arrancar |
| Plugin Maven | mismo `pom.xml`, `liquibase-maven-plugin` (fase `prepare-package`, goal `updateSQL`) | Genera `target/liquibase/migration.sql` en **modo offline** (sin BD) usando `liquibase-offline.properties` — útil para revisión por DBAs o despliegues que exigen SQL plano |
| Tests | `src/test/resources/application.yaml` | Liquibase ejecuta el mismo master contra H2 en modo PostgreSQL (`ddl-auto: none`) — los tests validan también las migraciones |

Convención de catalog: changesets **XML estructurado** (`createTable`, `addForeignKeyConstraint`, `loadData`), separación `ddl/` (numerados 001-0xx) y `dml/` (numerados 101-1xx), `labels="ddl"` / `labels="data,dml"`.

### arqui-notification-ms — master único + `contexts`

| Pieza | Fichero | Qué hace |
|---|---|---|
| Changelogs | `arqui-notification-ms-infrastructure-persistence-jdbc/src/main/resources/db/changelogs/changelog-0001.xml`, `0002...` | Un fichero por cambio, numeración incremental |
| Agregador | `db/db.changelog-master.xml` | Único para todos los entornos (2026-08-10: eran tres ficheros idénticos) |
| Filtro por entorno | `application-local.yml` → `contexts: local` · `application-cloud.yml` → `contexts: ${LIQUIBASE_CONTEXTS:cloud}` | Hoy ningún changeset lleva `context`, así que no filtra nada: está para que la primera semilla que se añada no llegue a cloud |
| Dependencia runtime | `arqui-notification-ms-infrastructure-persistence-jdbc/pom.xml` → **`spring-boot-starter-liquibase`** | Hasta 2026-08-10 declaraba solo `liquibase-core`: la autoconfiguración no estaba y **Liquibase no corría**. En local se tapaba con `sql.init` + `db/schema.sql`, eliminados al arreglarlo |
| Config runtime | `application.yml` → `spring.liquibase.change-log: classpath:db/db.changelog-master.xml` | Mismo master en los tres perfiles |

Convención de notification: changesets con `<sql dbms="postgresql">` crudo + `<rollback>` explícito.

### arqui-user-ms — changelogs en el módulo JPA, filtrado por `context` (Boot 3.5)

| Pieza | Fichero | Qué hace |
|---|---|---|
| Dependencia runtime | `arqui-user-ms-infrastructure-jpa/pom.xml` → `liquibase-core` | Activa la autoconfiguración de Spring Boot |
| Changelogs | `arqui-user-ms-infrastructure-jpa/src/main/resources/db/changelog/` | `db.changelog-master.xml` + `ddl/` + `dml/` + `data/mock-users.sql` — al estar en `src/main/resources` estándar no necesita trucos de empaquetado en el pom |
| Config runtime | `application.yml` → `spring.liquibase.change-log: classpath:db/changelog/db.changelog-master.xml` | Común a todos los profiles |
| Filtro por entorno | `application-local.yml` → `contexts: local` · `application-cloud.yml` → `contexts: cloud` | Los seeds de desarrollo (admin/user de prueba, 50 mocks) llevan `context="local"` y **nunca llegan a cloud**; los roles van sin context (datos de referencia universales) |
| Tests | `…-infrastructure-jpa/src/test/…/LiquibaseMigrationsIntegrationTest` | Postgres real con Testcontainers, master completo con `contexts: local` y **`ddl-auto: validate`**: valida además que las `@Entity` cuadran con el esquema migrado. Los tests del módulo `bootstrap` siguen con H2 + `create-drop` y Liquibase apagado — ahí no se prueban migraciones, y no hace falta |
| Adopción de BDs legacy | `preConditions onFail="MARK_RAN"` en DDL y seeds | Las BDs creadas en la era `ddl-auto: update` no fallan: el changeset se marca como ejecutado sin tocar nada |

Convención de user-ms: igual que catalog (XML estructurado, `ddl/` numerado 001-0xx, `dml/` 101-1xx) pero con dos añadidos didácticos: **`context` para separar seeds por entorno** y **`preConditions` de adopción** para migrar una BD que ya existía.

> Histórico: user-ms usaba `ddl-auto: update` + `data-postgres.sql` (sin gestión de
> esquema en cloud). Migrado a Liquibase en junio 2026; el `data-postgres.sql` se
> convirtió en los changesets `101`-`103` y fue eliminado.

### arqui-product-ms — changelogs en el módulo de persistencia, `context` para seeds (Boot 4.1)

| Pieza | Fichero | Qué hace |
|---|---|---|
| Dependencia runtime | `arqui-product-ms-infrastructure-persistence-jdbc/pom.xml` → **`spring-boot-starter-liquibase`** | Ver gotcha abajo |
| Changelogs | `arqui-product-ms-infrastructure-persistence-jdbc/src/main/resources/db/changelogs/` | `changelog-0001-schema.xml` (product, price_history, outbox, réplicas masterdata) + `changelog-0002-masterdata-seed.xml` |
| Config runtime | `application.yml` → `spring.liquibase.change-log: classpath:db/changelog.xml` | Agregador único |
| Filtro por entorno | `application-local.yml` → `contexts: local` | Las semillas de réplicas de masterdata solo en local (en cloud llegarán por eventos de catalog-ms) |
| Tests | `…-persistence-jdbc/src/test/resources/application.yml` → `change-log: classpath:db/changelog.xml` | Los ITs ejecutan las **migraciones reales** (§6.8). Se eliminó el `schema-test.sql` espejo, que podía divergir. Excepción: `OutboxRelayIntegrationTest`, que no levanta contexto Spring y usa un `outbox-schema-test.sql` acotado a esa tabla |

> **Gotcha Boot 4 (mismo patrón que el del tracing):** las autoconfiguraciones están
> modularizadas — `liquibase-core` solo **no** activa nada; sin el módulo
> `org.springframework.boot:spring-boot-liquibase` en el classpath, `spring.liquibase.*`
> se ignora **en silencio** y el esquema nunca se crea (descubierto en la verificación
> E2E de product-ms: la app arranca perfectamente y falla en la primera query). En
> Boot 3 (user-ms) basta `liquibase-core`. **La forma de no tropezar es declarar
> `spring-boot-starter-liquibase`**, que arrastra ambos: es la convención desde 2026-08-10.

### arqui-order-ms — mismo patrón que product-ms, 11 tablas + índices parciales

| Pieza | Fichero | Qué hace |
|---|---|---|
| Dependencia runtime | `arqui-order-ms-infrastructure-persistence-jdbc/pom.xml` → **`spring-boot-starter-liquibase`** | El gotcha ya se conocía de product-ms; aplicado desde el primer commit |
| Changelogs | `arqui-order-ms-infrastructure-persistence-jdbc/src/main/resources/db/changelogs/` | `changelog-0001-schema.xml`: las 11 tablas de `orderdb` (orders, order_line, stock_item, stock_reservation, stock_movement, product_replica, pay_payment_intent, pay_payment_event, outbox, processed_events, md_tax_rate) |
| Índices parciales | mismo changelog | expiración (`WHERE status='PENDING_PAYMENT'`) y "como mucho un intento de pago en vuelo" (`uq_pay_intent_in_flight ... WHERE status IN ('CREATED','SUBMITTED')`, I-12) — ambos exigen `PostgreSQL`, Liquibase los declara con `<sql>` crudo |
| Config runtime | `application.yml` → `spring.liquibase.change-log: classpath:db/changelog.xml` | Agregador único, mismo patrón que product-ms |
| Filtro por entorno | `application-local.yml` → `contexts: local` | Siembra de `md_tax_rate` solo en local |
| Tests | los IT de `bootstrap` (`AbstractIntegrationTest`) arrancan el contexto Spring completo con Liquibase real, no un espejo SQL — a diferencia de product-ms, aquí el DDL de producción se ejercita directamente en cada test |

> **Versión de concurrencia y Liquibase**: las 3 tablas de agregados con `@Version`
> (`orders`, `stock_item`, `pay_payment_intent`) llevan su columna `version BIGINT NOT NULL`
> desde el changelog inicial — no fue necesario un changeset de migración porque el bug de
> optimistic locking (ver [architecture.md](architecture.md#persistencia)) estaba en el
> código de los adapters, no en el esquema.

---

### arqui-billing-ms — 5 tablas, DDL en `<sql>` crudo (fase 4)

| Pieza | Fichero | Qué hace |
|---|---|---|
| Dependencia runtime | `arqui-billing-ms-infrastructure-persistence-jdbc/pom.xml` → **`spring-boot-starter-liquibase`** | Mismo gotcha de Boot 4 que product/order: sin el segundo, `spring.liquibase.*` se ignora en silencio |
| Changelogs | `arqui-billing-ms-infrastructure-persistence-jdbc/src/main/resources/db/changelogs/` | `changelog-0001-schema.xml`: las 5 tablas de `billingdb` (invoice, invoice_line, invoice_tax_line, invoice_series, processed_events) |
| Estilo del DDL | mismo changelog | `<sql dbms="postgresql">` crudo en lugar de `<createTable>` — el esquema usa tipos y restricciones propios de Postgres y el SQL literal se lee mejor que su equivalente en XML |
| Config runtime | `application.yml` → `spring.liquibase.change-log: classpath:db/changelog.xml` | Agregador único, mismo patrón que product/order. **Sin `contexts`**: billing no siembra datos de demo |
| Tests | los IT de `bootstrap` arrancan el contexto Spring completo con Liquibase real (patrón de order-ms) | El DDL de producción se ejercita en cada test |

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
| Filtrar seeds por entorno | `LIQUIBASE_CONTEXTS=cloud` (o el `contexts` del profile) |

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

### 4.4 Crear un índice sobre una tabla con datos

Con las tablas pequeñas o vacías de hoy, un índice es un changeset normal y no hay nada que
pensar:

```xml
<changeSet id="004-idx-orders-user" author="vugarrio">
    <sql dbms="postgresql">CREATE INDEX idx_orders_user_id ON orders(user_id);</sql>
    <rollback>
        <sql dbms="postgresql">DROP INDEX IF EXISTS idx_orders_user_id;</sql>
    </rollback>
</changeSet>
```

**El problema aparece con volumen.** En PostgreSQL, `CREATE INDEX` toma un lock `SHARE`: permite
leer pero **bloquea INSERT, UPDATE y DELETE** hasta que termina de construirse. Sobre una tabla
grande eso es una caída de servicio parcial de minutos.

La salida es `CONCURRENTLY`, que construye el índice sin bloquear escrituras a costa de tardar
más y recorrer la tabla dos veces. Y **PostgreSQL prohíbe ejecutarlo dentro de una transacción**,
mientras que Liquibase envuelve cada changeset en una — de ahí `runInTransaction="false"`:

```xml
<changeSet id="004-idx-orders-user" author="vugarrio" runInTransaction="false">
    <sql dbms="postgresql">CREATE INDEX CONCURRENTLY idx_orders_user_id ON orders(user_id);</sql>
    <rollback>
        <sql dbms="postgresql">DROP INDEX CONCURRENTLY IF EXISTS idx_orders_user_id;</sql>
    </rollback>
</changeSet>
```

#### Las cuatro cosas que hay que saber antes de usarlo

**1. `failOnError="false"` NO es una alternativa a `runInTransaction="false"`.** Circula ese
consejo y es peligroso: son atributos sin relación.

| Atributo | Qué hace |
|---|---|
| `runInTransaction="false"` | Saca el changeset de la transacción. Es lo **único** que hace posible `CONCURRENTLY` |
| `failOnError="false"` | *"Si esto falla, sigue"*. No arregla nada: **oculta el fallo** |

Con `failOnError="false"`, Postgres rechaza el `CONCURRENTLY`, Liquibase se traga el error y marca
el changeset como aplicado. Te quedas **sin índice y sin error**, y lo descubres cuando una query
empieza a tardar diez segundos.

**2. Un `CONCURRENTLY` interrumpido deja un índice INVÁLIDO.** No lo usa el planificador, pero las
escrituras siguen pagándolo. Hay que localizarlo y borrarlo a mano antes de reintentar:

```sql
SELECT indexrelid::regclass FROM pg_index WHERE NOT indisvalid;
```

**3. Sin transacción, un changeset = UNA sentencia.** Si la segunda falla, la primera ya se aplicó
y no hay rollback que la deshaga. Los changesets de este repo agrupan `CREATE TABLE` con sus
índices en un solo `<sql>`, y eso **deja de ser seguro** en cuanto quitas la transacción: un
índice concurrente va siempre en su propio changeset.

**4. El rollback también necesita `CONCURRENTLY`.** Un `DROP INDEX` normal vuelve a bloquear.

#### Cuándo aplicarlo

**Hoy no.** Ningún changeset del repo usa `runInTransaction` y es lo correcto: las tablas no
tienen volumen, un `CREATE INDEX` tarda milisegundos, y sacar el changeset de la transacción
cuesta algo real — se pierde la atomicidad del DDL transaccional de PostgreSQL, que es lo que
garantiza que un changeset a medias no exista.

**El disparador es que el bloqueo se note**, no el tamaño del proyecto. Y ojo con la interacción
con el arranque: hoy la migración corre al levantar la aplicación, y un índice concurrente sobre
una tabla grande puede tardar minutos — el probe de Kubernetes mata el pod y vuelve a empezar. Es
otro motivo para sacar la migración a un Job cuando llegue el despliegue (§6, "Cuando haya
Kubernetes").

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

2. **Todo changeset lleva `<rollback>`.** Los 27 changesets de los cuatro micros nuevos lo cumplen, y con `<sql>` crudo no es opcional: no hay rollback automático que te salve. Sin rollback no hay vuelta atrás automatizable (`liquibase rollback-count 1`) y el plan de marcha atrás de un despliegue se convierte en "SQL a mano a las 3 de la mañana".

3. **Un changeset = un cambio atómico.** PostgreSQL soporta DDL transaccional, pero Liquibase marca el progreso por changeset: si metes 5 cambios en uno y falla el 4º, el estado intermedio es más difícil de razonar. Tabla + sus constraints + sus índices sí pueden ir juntos (como hace `002-create-provincia`); tabla A y tabla B no relacionadas, no.

4. **`id` descriptivo + `author` real.** `id="006-add-pais-iso3" author="vugarrio"`, no `id="6" author="liquibase"`. El log de `DATABASECHANGELOG` es la historia forense de tu esquema: que se lea.

5. **`ddl-auto: validate` siempre que haya Liquibase.** Es el cinturón de seguridad: si una `@Entity` y el esquema divergen, la app no arranca. `update` + Liquibase juntos es la receta para esquemas fantasma que ninguna migración documenta.

6. **DDL y DML separados, con `labels`/`context`.** Catalog separa `ddl/` de `dml/` y etiqueta los changesets. User-ms va un paso más allá: sus seeds de desarrollo llevan `context="local"` y cada profile fija `spring.liquibase.contexts`, de modo que los usuarios de prueba **no pueden** llegar a cloud. Notification lo hacía con agregadores por entorno hasta 2026-08-10; hoy usa `contexts` como los demás. **El patrón del monorepo es `contexts`; no lo mezcles con agregadores dentro de un mismo micro.** Ojo: `contexts` vacío significa "ejecutar TODO" — por eso cada profile debe declararlo.

7. **`preConditions` en todo lo destructivo.** `columnExists`, `tableExists`, `sqlCheck` antes de drops y deletes. Convierte fallos crípticos en no-ops controlados (`MARK_RAN`) o errores claros (`HALT`).

8. **Las migraciones se prueban en CI.** Los cinco micros propios tienen un `LiquibaseMigrationsIntegrationTest` en su módulo de persistencia: levanta un PostgreSQL limpio con Testcontainers, aplica el master completo y comprueba las tablas, el recuento de `DATABASECHANGELOG` y que no quede el lock tomado. En user-ms además corre con `ddl-auto: validate`, así que valida que las `@Entity` cuadran con el esquema migrado. Un changeset roto muere en la build, no en la BD de nadie.

9. **`tag` por release.** Tras cada versión desplegada: `liquibase tag v1.2.0`. Habilita `rollback v1.1.0` como operación de un comando. Barato hoy, oro en el incidente.

10. **El SQL generado (`migration.sql`) es un artefacto de revisión, no de ejecución manual.** Si un entorno exige ejecutar SQL a mano (DBAs), que sea ese fichero generado por `updateSQL` — nunca SQL escrito aparte, porque entonces `DATABASECHANGELOG` deja de reflejar la realidad. Para ese flujo existe también `liquibase changelog-sync` (marca como aplicado sin ejecutar).

### Formato de los changesets: SQL crudo en los micros nuevos, XML estructurado en los legacy

No es un descuido de un micro: es una divergencia por generaciones, y las dos formas son
correctas en su contexto.

| Micros | Formato | Changesets con `<rollback>` |
|---|---|---|
| product, order, billing, notification | `<sql dbms="postgresql">` | 27 de 27 |
| catalog, user-ms | XML estructurado (`createTable`, `addForeignKeyConstraint`) | todos |

**Los micros nuevos usan SQL crudo a propósito**, no por pereza:

- **La portabilidad del XML no vale nada aquí**: database-per-service, los seis sobre PostgreSQL.
  No hay ningún escenario de cambio de motor que justifique el coste.
- **El SQL crudo expresa lo que el XML no**: `JSONB`, índices parciales
  (`WHERE published_at IS NULL`), `TIMESTAMPTZ`, `gen_random_uuid()`. Con XML estructurado
  acabarías metiendo `<sql>` igual para esos casos y tendrías dos formatos mezclados.
- **El rollback automático se sustituye por uno explícito**, y se cumple al 100 %: es la regla 2,
  y no admite excepción precisamente porque con `<sql>` no hay red.

**Qué NO hacer**: mezclar los dos formatos dentro de un mismo micro, o escribir un `<sql>` sin
su `<rollback>`.

### Lo que no funciona: el `updateSQL` offline de catalog-ms

catalog-ms configura el `liquibase-maven-plugin` con `liquibase-offline.properties` para generar
`target/liquibase/migration.sql` en cada `prepare-package`, pensado como artefacto de revisión
para DBAs. **Desde junio de 2026 genera un fichero con solo la cabecera y ninguna sentencia.**

La causa: sin conexión, Liquibase sustituye la tabla `DATABASECHANGELOG` por un
`databasechangelog.csv` en disco. La primera ejecución generó el SQL bueno y de paso marcó los 10
changesets como aplicados en ese CSV; desde entonces cada ejecución responde *"Database is up to
date, no changesets to execute"*.

Dos consecuencias, y ninguna se arregla aquí porque **catalog-ms es externo y no se toca**:

1. El `migration.sql` que hay en `target/` **no sirve para revisar nada**. No te apoyes en él.
2. El CSV se escribe en el directorio desde el que lanzas Maven, así que aparecía en la raíz del
   monorepo y en la de catalog. Está en `.gitignore` desde 2026-08-10.

Si algún día se retoma: el estado offline debe vivir bajo `target/` para que `mvn clean` lo
resetee, o el plugin sobra.

### Cuando haya Kubernetes: la migración sale del arranque

Hoy los seis micros migran al arrancar la aplicación, y **está bien**: no hay despliegue en
cloud, y montar un pipeline de migración sin entorno donde desplegarlo sería coste sin retorno
([design-drivers.md](design-drivers.md#aplazado-no-ahora--sí-más-adelante-cuando-el-sistema-lo-pida)).

**Disparador: el primer despliegue real en Kubernetes.** Ese día la migración se saca del arranque
a un Job previo al rollout (o un init container), por tres motivos:

1. **Privilegio mínimo.** Si migra la aplicación, su usuario de runtime necesita `CREATE`/`ALTER`
   permanentemente. Migrando desde fuera, la credencial con DDL solo existe durante el despliegue.
2. **El lock huérfano.** Si el pod que tiene `DATABASECHANGELOGLOCK` muere a media migración —OOM,
   probe timeout, desalojo—, la fila se queda tomada y **todos** los arranques posteriores se
   bloquean hasta que alguien ejecute `liquibase releaseLocks` a mano.
3. **Diagnóstico.** Una migración que falla en un Job es un despliegue detenido con su log; la
   misma fallando al arrancar es un `CrashLoopBackOff` a mitad de rollout.

Lo que **no** es un motivo, aunque se repita mucho: *"las réplicas se pelean y hay deadlock"*.
No lo hay — para eso existe `DATABASECHANGELOGLOCK`: uno migra y los demás esperan.

> Ojo al apagarlo: con `spring.liquibase.enabled: false` nada comprueba al arrancar que el
> esquema sea el esperado. En los micros JPA queda la red de `ddl-auto: validate`; en Spring Data
> JDBC **no hay ninguna**, y te enteras en la primera consulta. El pipeline necesita un smoke test
> después de migrar.

> ~~arqui-user-ms sin Liquibase~~ — **Resuelto en junio 2026**: migrado con DDL
> estructurado, seeds por `context` y `preConditions` de adopción. Verificado:
> migración en BD limpia (4 changesets, 110 filas), idempotencia en segundo
> arranque (0 changesets), `ddl-auto: validate` pasando y login funcional con
> los usuarios sembrados.
