package es.ugarrio.arqui.order.application.promotion.command;

import es.ugarrio.arqui.order.domain.shared.Money;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * UC-13. type: PERCENT | FIXED_AMOUNT (plano; el use case lo traduce a DiscountType).
 * La validación de negocio (I-21) es del dominio, no de este comando.
 */
public record CreateCouponCommand(String code, String type, BigDecimal value,
                                  Money minOrderAmount, Instant validFrom, Instant validUntil,
                                  Integer maxRedemptions, UUID createdBy) {
}
