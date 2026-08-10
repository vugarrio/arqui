package com.arqui.order.infrastructure.persistence.cart.adapter;

import com.arqui.order.application.port.out.cart.CartRepository;
import com.arqui.order.domain.cart.Cart;
import com.arqui.order.domain.cart.CartLine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Carrito en Redis (y solo Redis). Clave cart:{cartId}, valor JSON
 * {lines: [{productId, quantity, addedAt}], couponCode} (I-15 + anotación de cupón fase 4).
 * Lectura tolerante con el formato legado (array plano de líneas, pre-cupones): un carrito
 * vivo de antes del despliegue no se pierde. TTL DESLIZANTE (~7 días, A-6): save y findById
 * lo renuevan — toda interacción cuenta.
 *
 * delete() se DIFIERE a after-commit si hay transacción activa (checkout, diseño §4.2):
 * que el commit del pedido falle no puede dejar al cliente sin carrito Y sin pedido. Redis
 * y Postgres NUNCA en la misma transacción. Serialización con Jackson 3 (tools.jackson),
 * alineada con Boot 4.
 */
@Repository
public class RedisCartRepository implements CartRepository {

    private static final Logger log = LoggerFactory.getLogger(RedisCartRepository.class);
    private static final String KEY_PREFIX = "cart:";
    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final TypeReference<List<CartLineDto>> LINES_TYPE = new TypeReference<>() {
    };

    private final StringRedisTemplate redis;
    private final Duration ttl;

    public RedisCartRepository(StringRedisTemplate redis,
                               @Value("${order.cart.ttl:P7D}") Duration ttl) {
        this.redis = redis;
        this.ttl = ttl;
    }

    /** Línea serializada en Redis: exactamente lo que I-15 permite. */
    private record CartLineDto(String productId, int quantity, String addedAt) {
    }

    /** Documento del carrito: líneas + anotación de cupón (fase 4). */
    private record CartDto(List<CartLineDto> lines, String couponCode) {
    }

    @Override
    public Optional<Cart> findById(String cartId) {
        String json = redis.opsForValue().get(key(cartId));
        if (json == null) {
            return Optional.empty();
        }
        redis.expire(key(cartId), ttl); // TTL deslizante: leer renueva
        var dto = parse(json);
        var lines = dto.lines().stream()
                .map(d -> new CartLine(java.util.UUID.fromString(d.productId()), d.quantity(),
                        Instant.parse(d.addedAt())))
                .toList();
        return Optional.of(Cart.reconstitute(cartId, lines, dto.couponCode()));
    }

    /** Formato legado (array plano, pre-cupones) → documento sin cupón. */
    private static CartDto parse(String json) {
        if (json.stripLeading().startsWith("[")) {
            return new CartDto(MAPPER.readValue(json, LINES_TYPE), null);
        }
        return MAPPER.readValue(json, CartDto.class);
    }

    @Override
    public void save(Cart cart) {
        var dtos = cart.lines().stream()
                .map(l -> new CartLineDto(l.productId().toString(), l.quantity(), l.addedAt().toString()))
                .toList();
        var document = new CartDto(dtos, cart.couponCode());
        redis.opsForValue().set(key(cart.cartId()), MAPPER.writeValueAsString(document), ttl);
    }

    @Override
    public void delete(String cartId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            // Checkout: diferir a after-commit — si el pedido no se confirma, el carrito sobrevive.
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    doDelete(cartId);
                }
            });
            return;
        }
        doDelete(cartId);
    }

    private void doDelete(String cartId) {
        try {
            redis.delete(key(cartId));
        } catch (RuntimeException e) {
            // El carrito ya comprado sobrevive: molesto, no peligroso (I-14 evita el pedido doble).
            log.warn("No se pudo borrar el carrito {}: {}", cartId, e.getMessage());
        }
    }

    private static String key(String cartId) {
        return KEY_PREFIX + cartId;
    }
}
