-- Script ejecutado por PostgreSQL en el primer arranque del contenedor
-- Los ficheros en /docker-entrypoint-initdb.d se ejecutan en orden alfabético

-- Base de datos del servicio de notificaciones
CREATE DATABASE notificationdb
    WITH OWNER = arqui_owner
    ENCODING = 'UTF8';

-- Base de datos del servicio de catálogo
CREATE DATABASE catalogdb
    WITH OWNER = arqui_owner
    ENCODING = 'UTF8';

-- Base de datos del servicio de producto (database-per-service: solo product-ms la toca)
-- OJO: este script solo corre en el PRIMER arranque del volumen; si ya tienes el volumen
-- creado, ejecuta a mano:  docker exec arqui_postgres psql -U arqui_owner -d postgres \
--   -c "CREATE DATABASE productdb WITH OWNER = arqui_owner ENCODING = 'UTF8';"
CREATE DATABASE productdb
    WITH OWNER = arqui_owner
    ENCODING = 'UTF8';

-- Base de datos del servicio de pedidos (database-per-service: solo order-ms la toca)
-- OJO: este script solo corre en el PRIMER arranque del volumen; si ya tienes el volumen
-- creado, ejecuta a mano:  docker exec arqui_postgres psql -U arqui_owner -d postgres \
--   -c "CREATE DATABASE orderdb WITH OWNER = arqui_owner ENCODING = 'UTF8';"
CREATE DATABASE orderdb
    WITH OWNER = arqui_owner
    ENCODING = 'UTF8';

-- Base de datos del servicio de facturación (database-per-service: solo billing-ms la toca)
-- OJO: este script solo corre en el PRIMER arranque del volumen; si ya tienes el volumen
-- creado, ejecuta a mano:  docker exec arqui_postgres psql -U arqui_owner -d postgres \
--   -c "CREATE DATABASE billingdb WITH OWNER = arqui_owner ENCODING = 'UTF8';"
CREATE DATABASE billingdb
    WITH OWNER = arqui_owner
    ENCODING = 'UTF8';
