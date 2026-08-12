package es.ugarrio.arqui.product.domain.model;

import es.ugarrio.arqui.product.domain.event.PriceChanged;
import es.ugarrio.arqui.product.domain.event.ProductDiscontinued;
import es.ugarrio.arqui.product.domain.event.ProductEvent;
import es.ugarrio.arqui.product.domain.event.ProductPublished;
import es.ugarrio.arqui.product.domain.event.ProductSnapshot;
import es.ugarrio.arqui.product.domain.event.ProductUpdated;
import es.ugarrio.arqui.product.domain.exception.InvalidProductDataException;
import es.ugarrio.arqui.product.domain.exception.InvalidProductStateException;
import es.ugarrio.arqui.product.domain.exception.ProductNotPublishableException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Aggregate root del contexto Producto: ficha comercial, precio vigente, ciclo de vida
 * e historial de precios — todo dentro de la misma frontera de consistencia.
 *
 * Invariantes protegidos aquí (ver analysis.md):
 * - I-3 transiciones: switch exhaustivo sobre el sealed {@link ProductStatus}
 * - I-4/I-5/I-6 completitud comercial: {@link #publish} y toda edición en PUBLICADO
 * - I-7 historial sin huecos/solapes: POR CONSTRUCCIÓN en {@link #changePrice}
 *   (cierra la vigencia anterior y abre la nueva en el mismo instante; no existe otra
 *   API para tocar el historial)
 *
 * Los eventos de dominio se acumulan y la application los extrae con
 * {@link #pullDomainEvents()} para entregarlos al publicador (outbox) en la misma
 * transacción que el save.
 */
public class Product {

    private final ProductId id;
    private final Sku sku;
    private final ProductType type;

    private String name;
    private String description;
    private ProductStatus status;
    private MasterdataRefs masterdataRefs;
    private String mainImageUrl;
    private DigitalAssetRef digitalAssetRef;
    private Money currentPrice;

    private final List<PricePeriod> priceHistory;
    private final long version;
    private final List<ProductEvent> domainEvents = new ArrayList<>();

    private Product(ProductId id, Sku sku, String name, String description, ProductType type,
                    ProductStatus status, MasterdataRefs masterdataRefs, String mainImageUrl,
                    DigitalAssetRef digitalAssetRef, Money currentPrice,
                    List<PricePeriod> priceHistory, long version) {
        this.id = id;
        this.sku = sku;
        this.name = name;
        this.description = description;
        this.type = type;
        this.status = status;
        this.masterdataRefs = masterdataRefs;
        this.mainImageUrl = mainImageUrl;
        this.digitalAssetRef = digitalAssetRef;
        this.currentPrice = currentPrice;
        this.priceHistory = new ArrayList<>(priceHistory);
        this.version = version;
    }

    // ------------------------------------------------------------------ factorías

    /** UC-01: alta en BORRADOR. Sin evento externo: el borrador es asunto interno del contexto. */
    public static Product createDraft(Sku sku, String name, ProductType type, String description,
                                      MasterdataRefs masterdataRefs, String mainImageUrl,
                                      DigitalAssetRef digitalAssetRef, Money initialPrice,
                                      String createdBy, Instant now) {
        requireNonNull(sku, "El SKU es obligatorio");
        requireName(name);
        requireNonNull(type, "El tipo de producto es obligatorio");
        requireNonNull(masterdataRefs, "Las referencias de masterdata son obligatorias");
        requireNonNull(initialPrice, "El precio inicial es obligatorio");
        requireNonNull(now, "El instante de alta es obligatorio");
        requireAssetCoherentWithType(type, digitalAssetRef);

        var initialPeriod = new PricePeriod(initialPrice, now, null, "Precio inicial", createdBy);
        return new Product(ProductId.newId(), sku, name, description, type,
                new ProductStatus.Draft(), masterdataRefs, mainImageUrl, digitalAssetRef,
                initialPrice, List.of(initialPeriod), 0L);
    }

    /** Reconstitución desde persistencia (adapter JPA). No emite eventos ni re-valida negocio. */
    public static Product reconstitute(ProductId id, Sku sku, String name, String description,
                                       ProductType type, ProductStatus status,
                                       MasterdataRefs masterdataRefs, String mainImageUrl,
                                       DigitalAssetRef digitalAssetRef, Money currentPrice,
                                       List<PricePeriod> priceHistory, long version) {
        return new Product(id, sku, name, description, type, status, masterdataRefs,
                mainImageUrl, digitalAssetRef, currentPrice, priceHistory, version);
    }

    // ------------------------------------------------------------- comportamiento

    /**
     * UC-02: edición de ficha (nunca el precio, nunca el tipo, nunca el SKU).
     * En PUBLICADO exige mantener la completitud comercial (I-4 "en toda edición posterior")
     * y emite ProductUpdated con snapshot completo.
     */
    public void updateDetails(String name, String description, String mainImageUrl,
                              MasterdataRefs masterdataRefs, DigitalAssetRef digitalAssetRef,
                              MasterdataVerification verification, Instant now) {
        switch (status) {
            case ProductStatus.Discontinued _ ->
                    throw new InvalidProductStateException("Un producto descatalogado no se edita (I-3: estado terminal)");
            case ProductStatus.Draft _ ->
                    applyDetails(name, description, mainImageUrl, masterdataRefs, digitalAssetRef);
            case ProductStatus.Published published -> {
                applyDetails(name, description, mainImageUrl, masterdataRefs, digitalAssetRef);
                var missing = missingForPublication(verification);
                if (!missing.isEmpty()) {
                    throw new ProductNotPublishableException(missing);
                }
                domainEvents.add(new ProductUpdated(snapshot(published.publishedAt()), now));
            }
        }
    }

    /**
     * UC-03: BORRADOR → PUBLICADO. Valida completitud comercial (I-4), artefacto digital
     * (I-5) y masterdata estricta (I-6); si falta algo, rechaza con la lista de carencias.
     */
    public void publish(MasterdataVerification verification, Instant now) {
        switch (status) {
            case ProductStatus.Draft _ -> {
                var missing = missingForPublication(verification);
                if (!missing.isEmpty()) {
                    throw new ProductNotPublishableException(missing);
                }
                this.status = new ProductStatus.Published(now);
                domainEvents.add(new ProductPublished(snapshot(now), now));
            }
            case ProductStatus.Published _ ->
                    throw new InvalidProductStateException("El producto ya está publicado");
            case ProductStatus.Discontinued _ ->
                    throw new InvalidProductStateException("Un producto descatalogado no se repone (I-3: estado terminal)");
        }
    }

    /**
     * UC-04: nuevo precio vigente con motivo y autor. I-7 por construcción: la vigencia
     * anterior se cierra en el MISMO instante en que abre la nueva. Emite PriceChanged
     * solo en PUBLICADO (en borrador es edición interna, no noticia).
     */
    public void changePrice(Money newPrice, String reason, String changedBy, Instant now) {
        if (status instanceof ProductStatus.Discontinued) {
            throw new InvalidProductStateException("Un producto descatalogado no cambia de precio (I-3: estado terminal)");
        }
        requireNonNull(newPrice, "El nuevo precio es obligatorio");

        int currentIndex = priceHistory.size() - 1;
        var current = priceHistory.get(currentIndex);
        priceHistory.set(currentIndex, current.closedAt(now));
        priceHistory.add(new PricePeriod(newPrice, now, null, reason, changedBy));

        var previousPrice = this.currentPrice;
        this.currentPrice = newPrice;

        if (status instanceof ProductStatus.Published) {
            domainEvents.add(new PriceChanged(id, sku, previousPrice, newPrice, reason, now));
        }
    }

    /** UC-05: PUBLICADO → DESCATALOGADO (terminal). La ficha se conserva; el SKU queda reservado (A-6). */
    public void discontinue(String reason, Instant now) {
        switch (status) {
            case ProductStatus.Published _ -> {
                this.status = new ProductStatus.Discontinued(now, reason);
                domainEvents.add(new ProductDiscontinued(id, sku, reason, now));
            }
            case ProductStatus.Draft _ ->
                    throw new InvalidProductStateException("Solo se descataloga un producto publicado (I-3); un borrador se elimina, no se descataloga");
            case ProductStatus.Discontinued _ ->
                    throw new InvalidProductStateException("El producto ya está descatalogado");
        }
    }

    /** Extrae y limpia los eventos acumulados. La application los entrega al outbox en la misma tx. */
    public List<ProductEvent> pullDomainEvents() {
        var events = List.copyOf(domainEvents);
        domainEvents.clear();
        return events;
    }

    // ------------------------------------------------------------------ privados

    private void applyDetails(String name, String description, String mainImageUrl,
                              MasterdataRefs masterdataRefs, DigitalAssetRef digitalAssetRef) {
        requireName(name);
        requireNonNull(masterdataRefs, "Las referencias de masterdata son obligatorias");
        requireAssetCoherentWithType(type, digitalAssetRef);
        this.name = name;
        this.description = description;
        this.mainImageUrl = mainImageUrl;
        this.masterdataRefs = masterdataRefs;
        this.digitalAssetRef = digitalAssetRef;
    }

    private List<String> missingForPublication(MasterdataVerification verification) {
        requireNonNull(verification, "La verificación de masterdata es obligatoria para publicar");
        var missing = new ArrayList<String>();
        if (description == null || description.isBlank()) {
            missing.add("descripción");
        }
        if (mainImageUrl == null || mainImageUrl.isBlank()) {
            missing.add("imagen principal");
        }
        // precio > 0 y nombre: garantizados por Money (I-1) y por applyDetails/createDraft
        if (type == ProductType.DIGITAL && digitalAssetRef == null) {
            missing.add("referencia de artefacto de entrega digital (I-5)");
        }
        missing.addAll(verification.unknownRefs()); // I-6 estricta
        return missing;
    }

    private ProductSnapshot snapshot(Instant publishedAt) {
        return new ProductSnapshot(id, sku, name, description, type, masterdataRefs,
                currentPrice, mainImageUrl, digitalAssetRef, publishedAt);
    }

    private static void requireName(String name) {
        if (name == null || name.isBlank()) {
            throw new InvalidProductDataException("El nombre del producto es obligatorio");
        }
    }

    private static void requireNonNull(Object value, String message) {
        if (value == null) {
            throw new InvalidProductDataException(message);
        }
    }

    private static void requireAssetCoherentWithType(ProductType type, DigitalAssetRef assetRef) {
        if (type == ProductType.PHYSICAL && assetRef != null) {
            throw new InvalidProductDataException("Un producto físico no tiene artefacto digital (I-5)");
        }
    }

    // ------------------------------------------------------------------- getters

    public ProductId id() {
        return id;
    }

    public Sku sku() {
        return sku;
    }

    public String name() {
        return name;
    }

    public String description() {
        return description;
    }

    public ProductType type() {
        return type;
    }

    public ProductStatus status() {
        return status;
    }

    public MasterdataRefs masterdataRefs() {
        return masterdataRefs;
    }

    public String mainImageUrl() {
        return mainImageUrl;
    }

    public DigitalAssetRef digitalAssetRef() {
        return digitalAssetRef;
    }

    public Money currentPrice() {
        return currentPrice;
    }

    public List<PricePeriod> priceHistory() {
        return Collections.unmodifiableList(priceHistory);
    }

    public long version() {
        return version;
    }
}
