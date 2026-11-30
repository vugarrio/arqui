package es.ugarrio.arqui.user.domain.model;

public enum UserStatus {
    ACTIVE, // Usuario operativo. Puede acceder y usar el sistema con normalidad.
    INACTIVE, // Cuenta cerrada definitivamente. El usuario ya no pertenece al sistema (se fue
              // de la empresa, cuenta eliminada funcionalmente). Paso previo al hard delete
              // si existe periodo de gracia, o estado terminal si no.
    SUSPENDED // Inhabilitación temporal. El admin tiene motivos para bloquear el acceso pero
              // la situación es revisable (baja laboral, investigación interna, revisión de
              // permisos). Puede volver a ACTIVE.
}
