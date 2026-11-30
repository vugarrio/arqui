package es.ugarrio.arqui.order.domain.promotion;

import es.ugarrio.arqui.order.domain.exception.InvalidCouponDataException;
import es.ugarrio.arqui.order.domain.shared.Money;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

/**
 * Aggregate root del cupón: el CATÁLOGO de la promoción (baja escritura, lo toca el
 * gestor). El registro transaccional caliente es {@link CouponRedemption}, no este.
 * Casi inmutable: la única mutación legal es {@link #deactivate()} — los cupones no se
 * editan, se sustituyen (F4-A7: te equivocaste → desactiva y crea otro).
 *
 * Toda la validación de canje vive en {@link #quote}: la consulta sin efectos del carrito
 * y el canje bajo lock del checkout usan EXACTAMENTE la misma regla (D-F4-3) — solo
 * difieren en aislamiento y en si después se persiste el canje.
 */
public class Coupon {

    private final CouponId id;
    private final String code;
    private final DiscountType discountType;
    private final Money minOrderAmount;      // null salvo FixedAmount (I-21: obligatorio y > valor)
    private final Instant validFrom;
    private final Instant validUntil;
    private final Integer maxRedemptions;    // null = ilimitado
    private final Instant createdAt;
    private final UUID createdBy;
    private boolean active;

    /** Token de concurrencia opaco (@Version), como en el resto de roots. 0 en creación. */
    private long version;

    private Coupon(CouponId id, String code, DiscountType discountType, Money minOrderAmount,
                   Instant validFrom, Instant validUntil, Integer maxRedemptions,
                   Instant createdAt, UUID createdBy, boolean active, long version) {
        this.id = id;
        this.code = code;
        this.discountType = discountType;
        this.minOrderAmount = minOrderAmount;
        this.validFrom = validFrom;
        this.validUntil = validUntil;
        this.maxRedemptions = maxRedemptions;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
        this.active = active;
        this.version = version;
    }

    /** UC-13. Nace activo. Código normalizado (trim + MAYÚSCULAS). Valida I-21 completo. */
    public static Coupon create(CouponId id, String code, DiscountType discountType,
                                Money minOrderAmount, Instant validFrom, Instant validUntil,
                                Integer maxRedemptions, Instant now, UUID createdBy) {
        if (code == null || code.isBlank()) {
            throw new InvalidCouponDataException("El cupón requiere código");
        }
        var normalized = code.trim().toUpperCase(Locale.ROOT);
        if (!normalized.matches("[A-Z0-9][A-Z0-9_-]{2,29}")) {
            throw new InvalidCouponDataException(
                    "Código de cupón inválido (3-30 caracteres A-Z 0-9 - _): " + normalized);
        }
        if (discountType == null) {
            throw new InvalidCouponDataException("El cupón requiere tipo de descuento");
        }
        if (validFrom == null || validUntil == null || !validFrom.isBefore(validUntil)) {
            throw new InvalidCouponDataException("La ventana de validez exige desde < hasta");
        }
        if (maxRedemptions != null && maxRedemptions < 1) {
            throw new InvalidCouponDataException("El límite de usos debe ser >= 1 (o nulo = ilimitado)");
        }
        if (minOrderAmount != null && !minOrderAmount.isPositive()) {
            throw new InvalidCouponDataException("El mínimo de compra debe ser mayor que cero");
        }
        if (discountType instanceof DiscountType.FixedAmount(Money value)) {
            // I-21: garantiza total neto > 0 por construcción — no existen pedidos a 0 €
            if (minOrderAmount == null || minOrderAmount.minus(value).amount().signum() <= 0) {
                throw new InvalidCouponDataException(
                        "Un cupón de importe fijo exige mínimo de compra mayor que su valor (I-21)");
            }
        }
        if (createdBy == null) {
            throw new InvalidCouponDataException("El cupón requiere el gestor que lo crea");
        }
        return new Coupon(id, normalized, discountType, minOrderAmount, validFrom, validUntil,
                maxRedemptions, now, createdBy, true, 0L);
    }

    /** Reconstitución desde persistencia. No re-valida. */
    public static Coupon reconstitute(CouponId id, String code, DiscountType discountType,
                                      Money minOrderAmount, Instant validFrom, Instant validUntil,
                                      Integer maxRedemptions, Instant createdAt, UUID createdBy,
                                      boolean active, long version) {
        return new Coupon(id, code, discountType, minOrderAmount, validFrom, validUntil,
                maxRedemptions, createdAt, createdBy, active, version);
    }

    /**
     * ¿Puede canjearse este cupón para este total bruto, este cliente y este instante?
     * LA regla de negocio del canje, entera y en un solo sitio. Los datos que dependen
     * del registro de canjes (usos activos, "ya usado por este cliente") los aporta el
     * caso de uso — bajo lock en el checkout, en lectura simple en el carrito.
     * El mínimo de compra se valida sobre el total BRUTO (lo que el cliente entiende
     * por "compra mínima").
     */
    public QuoteResult quote(Money grossTotal, long activeRedemptions,
                             boolean userAlreadyRedeemed, Instant now) {
        if (!active) {
            return new QuoteResult.Denied(new CouponRejection.Inactive());
        }
        if (now.isBefore(validFrom)) {
            return new QuoteResult.Denied(new CouponRejection.NotYetValid());
        }
        if (now.isAfter(validUntil)) {
            return new QuoteResult.Denied(new CouponRejection.Expired());
        }
        if (userAlreadyRedeemed) {
            return new QuoteResult.Denied(new CouponRejection.AlreadyUsedByUser());
        }
        if (maxRedemptions != null && activeRedemptions >= maxRedemptions) {
            return new QuoteResult.Denied(new CouponRejection.Exhausted());
        }
        if (minOrderAmount != null && grossTotal.amount().compareTo(minOrderAmount.amount()) < 0) {
            return new QuoteResult.Denied(new CouponRejection.MinimumNotReached(minOrderAmount));
        }
        return new QuoteResult.Granted(discountType.discountFor(grossTotal));
    }

    /** UC-14: kill switch, idempotente. No hay activate(): revivir cupones es editar (F4-A7). */
    public void deactivate() {
        this.active = false;
    }

    public CouponId id() {
        return id;
    }

    public String code() {
        return code;
    }

    public DiscountType discountType() {
        return discountType;
    }

    public Money minOrderAmount() {
        return minOrderAmount;
    }

    public Instant validFrom() {
        return validFrom;
    }

    public Instant validUntil() {
        return validUntil;
    }

    public Integer maxRedemptions() {
        return maxRedemptions;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public UUID createdBy() {
        return createdBy;
    }

    public boolean isActive() {
        return active;
    }

    /** Token de concurrencia (@Version). Opaco. */
    public long version() {
        return version;
    }

    /** Lo llama SOLO el adapter JDBC tras un save (regla de la casa). */
    public void applyPersistedVersion(long persistedVersion) {
        this.version = persistedVersion;
    }
}
