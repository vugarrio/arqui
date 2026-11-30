package es.ugarrio.arqui.order.domain.cart;

import es.ugarrio.arqui.order.domain.exception.InvalidOrderDataException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Agregado de SESIÓN en Redis — de segunda categoría a propósito (análisis §4): tiene
 * identidad, frontera e invariantes (I-15), pero es efímero y reconstruible. No genera
 * eventos de negocio, no tiene outbox y jamás participa en transacciones con Postgres.
 * cartId = userId en fase 2 (A-1'); es String para no cerrar la puerta al carrito
 * anónimo de fase 3.
 */
public class Cart {

    private final String cartId;
    private final Map<UUID, CartLine> lines;
    private String couponCode; // anotación SIN valor contractual (fase 4, analysis §2b); null = sin cupón

    private Cart(String cartId, Map<UUID, CartLine> lines, String couponCode) {
        if (cartId == null || cartId.isBlank()) {
            throw new InvalidOrderDataException("El carrito requiere cartId");
        }
        this.cartId = cartId;
        this.lines = new LinkedHashMap<>(lines);
        this.couponCode = couponCode;
    }

    public static Cart empty(String cartId) {
        return new Cart(cartId, Map.of(), null);
    }

    public static Cart reconstitute(String cartId, List<CartLine> lines) {
        return reconstitute(cartId, lines, null);
    }

    public static Cart reconstitute(String cartId, List<CartLine> lines, String couponCode) {
        var map = new LinkedHashMap<UUID, CartLine>();
        for (var line : lines) {
            map.put(line.productId(), line);
        }
        return new Cart(cartId, map, couponCode);
    }

    /** UC-01: si la línea ya existe, suma cantidades (conserva el addedAt original). */
    public void addLine(UUID productId, int quantity, Instant now) {
        var existing = lines.get(productId);
        if (existing == null) {
            lines.put(productId, new CartLine(productId, quantity, now));
        } else {
            lines.put(productId, new CartLine(productId, existing.quantity() + quantity, existing.addedAt()));
        }
    }

    /** UC-03: cantidad absoluta (> 0; quitar es {@link #removeLine}). */
    public void changeQuantity(UUID productId, int quantity) {
        var existing = lines.get(productId);
        if (existing == null) {
            throw new InvalidOrderDataException("El producto no está en el carrito: " + productId);
        }
        lines.put(productId, new CartLine(productId, quantity, existing.addedAt()));
    }

    /** UC-03: quitar la última línea deja carrito vacío (válido). */
    public void removeLine(UUID productId) {
        if (lines.remove(productId) == null) {
            throw new InvalidOrderDataException("El producto no está en el carrito: " + productId);
        }
    }

    /**
     * UC-16: ANOTA el cupón (validado antes por el caso de uso contra promotion). No consume
     * uso ni congela descuento — solo el checkout tiene valor contractual (I-15, extendido).
     * Aplicar sobre uno existente lo reemplaza (máx. un cupón por pedido, I-24).
     */
    public void applyCoupon(String code) {
        if (code == null || code.isBlank()) {
            throw new InvalidOrderDataException("El cupón anotado requiere código");
        }
        this.couponCode = code;
    }

    /** UC-17: quita la anotación. Idempotente. */
    public void removeCoupon() {
        this.couponCode = null;
    }

    /** Código anotado; null si no hay cupón. */
    public String couponCode() {
        return couponCode;
    }

    public boolean isEmpty() {
        return lines.isEmpty();
    }

    public String cartId() {
        return cartId;
    }

    public List<CartLine> lines() {
        return new ArrayList<>(lines.values());
    }
}
