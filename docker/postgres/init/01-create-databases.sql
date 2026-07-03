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
