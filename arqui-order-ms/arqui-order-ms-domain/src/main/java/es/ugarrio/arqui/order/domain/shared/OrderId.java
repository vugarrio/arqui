package es.ugarrio.arqui.order.domain.shared;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;
import com.github.f4b6a3.uuid.UuidCreator;

import java.util.UUID;

/**
 * Identidad del pedido. Vive en {@code shared} (no en {@code order}) porque es el único
 * dato del pedido que la frontera del módulo payment tiene permitido conocer (I-18):
 * payment habla de "el pedido X", nunca de sus líneas ni de su stock.
 * UUID v7: time-ordered, eficiente en índices B-tree.
 */
public record OrderId(UUID value) {

    public OrderId {
        if (value == null) {
            throw new InvalidOrderDataException("El id del pedido es obligatorio");
        }
    }

    public static OrderId newId() {
        return new OrderId(UuidCreator.getTimeOrderedEpoch());
    }

    public static OrderId of(UUID value) {
        return new OrderId(value);
    }

    public static OrderId of(String value) {
        try {
            return new OrderId(UUID.fromString(value));
        } catch (IllegalArgumentException e) {
            throw new InvalidOrderDataException("Id de pedido inválido: " + value);
        }
    }
}
