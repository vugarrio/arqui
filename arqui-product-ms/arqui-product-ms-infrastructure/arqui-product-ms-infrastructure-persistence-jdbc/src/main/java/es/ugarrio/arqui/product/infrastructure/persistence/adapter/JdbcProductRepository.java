package es.ugarrio.arqui.product.infrastructure.persistence.adapter;

import es.ugarrio.arqui.product.application.common.PageResult;
import es.ugarrio.arqui.product.application.port.out.persistence.ProductRepository;
import es.ugarrio.arqui.product.application.product.command.ProductSearchCriteria;
import es.ugarrio.arqui.product.domain.model.Product;
import es.ugarrio.arqui.product.domain.model.ProductId;
import es.ugarrio.arqui.product.domain.model.Sku;
import es.ugarrio.arqui.product.infrastructure.persistence.entity.ProductEntity;
import es.ugarrio.arqui.product.infrastructure.persistence.mapper.ProductPersistenceMapper;
import es.ugarrio.arqui.product.infrastructure.persistence.repository.SpringDataProductRepository;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

/**
 * Adapter de persistencia del agregado (implementa el port {@code ProductRepository} de
 * application). CRUD por Spring Data JDBC; la búsqueda paginada con filtros dinámicos va
 * con SQL explícito (dos fases: página de ids + carga de agregados completos — volumen
 * editorial, no camino caliente).
 */
@Repository
public class JdbcProductRepository implements ProductRepository {

    private final SpringDataProductRepository springDataRepository;
    private final JdbcClient jdbcClient;
    private final Clock clock;

    public JdbcProductRepository(SpringDataProductRepository springDataRepository,
                                 JdbcClient jdbcClient,
                                 Clock clock) {
        this.springDataRepository = springDataRepository;
        this.jdbcClient = jdbcClient;
        this.clock = clock;
    }

    @Override
    public Product save(Product product) {
        var saved = springDataRepository.save(ProductPersistenceMapper.toEntity(product, clock.instant()));
        return ProductPersistenceMapper.toDomain(saved);
    }

    @Override
    public Optional<Product> findById(ProductId id) {
        return springDataRepository.findById(id.value()).map(ProductPersistenceMapper::toDomain);
    }

    @Override
    public Optional<Product> findBySku(Sku sku) {
        return springDataRepository.findBySku(sku.value()).map(ProductPersistenceMapper::toDomain);
    }

    @Override
    public boolean existsBySku(Sku sku) {
        return springDataRepository.existsBySku(sku.value());
    }

    @Override
    public PageResult<Product> search(ProductSearchCriteria criteria) {
        var where = new StringBuilder(" FROM product WHERE 1=1");
        var params = new MapSqlParameterSource();

        if (criteria.status() != null) {
            where.append(" AND estado = :estado");
            params.addValue("estado", criteria.status().name());
        }
        if (criteria.categoryId() != null) {
            where.append(" AND categoria_id = :categoriaId");
            params.addValue("categoriaId", criteria.categoryId());
        }
        if (criteria.text() != null) {
            where.append(" AND (nombre ILIKE :texto OR descripcion ILIKE :texto)");
            params.addValue("texto", "%" + criteria.text() + "%");
        }

        Long total = jdbcClient.sql("SELECT count(*)" + where).paramSource(params).query(Long.class).single();
        if (total == null || total == 0) {
            return new PageResult<>(List.of(), criteria.page(), criteria.size(), 0);
        }

        // UUID v7: el orden bytewise es el orden temporal → DESC = más reciente primero
        params.addValue("limit", criteria.size());
        params.addValue("offset", (long) criteria.page() * criteria.size());
        List<UUID> ids = jdbcClient.sql("SELECT id" + where + " ORDER BY id DESC LIMIT :limit OFFSET :offset")
                .paramSource(params)
                .query(UUID.class)
                .list();

        // Carga de agregados completos preservando el orden de la página
        Map<UUID, ProductEntity> byId = StreamSupport
                .stream(springDataRepository.findAllById(ids).spliterator(), false)
                .collect(Collectors.toMap(ProductEntity::id, Function.identity()));
        var content = ids.stream()
                .map(byId::get)
                .map(ProductPersistenceMapper::toDomain)
                .toList();

        return new PageResult<>(content, criteria.page(), criteria.size(), total);
    }
}
