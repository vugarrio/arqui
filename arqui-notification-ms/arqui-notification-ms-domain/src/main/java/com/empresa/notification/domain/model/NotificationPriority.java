package com.empresa.notification.domain.model;

/**
 * Enum de prioridad de la notificacion.
 * Influye en el orden de procesamiento y en alertas operacionales.
 */
public enum NotificationPriority {
    CRITICAL,
    HIGH,
    NORMAL,
    LOW
}
