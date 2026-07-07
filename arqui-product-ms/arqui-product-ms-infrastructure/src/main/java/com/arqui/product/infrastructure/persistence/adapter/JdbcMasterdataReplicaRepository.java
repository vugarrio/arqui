package com.arqui.product.infrastructure.persistence.adapter;

import com.arqui.product.application.port.out.persistence.MasterdataReplicaRepository;
import com.arqui.product.domain.model.MasterdataRefs;
import com.arqui.product.domain.model.MasterdataVerification;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Resuelve las referencias de masterdata contra las réplicas locales (md_categoria,
 * md_marca, md_tipo_iva) de productdb. Nunca llama a catalog-ms: masterdata jamás en
 * camino crítico (driver). Un solo roundtrip con tres EXISTS.
 *
 * Nota: se comprueba EXISTENCIA, no el flag activo — qué hacer con categorías
 * desactivadas que aún tienen productos publicados es decisión de negocio pendiente
 * del PO (anotada en el análisis).
 */
@Repository
public class JdbcMasterdataReplicaRepository implements MasterdataReplicaRepository {

    private static final String VERIFY_SQL = """
            SELECT EXISTS(SELECT 1 FROM md_categoria WHERE id = :categoryId) AS category_known,
                   EXISTS(SELECT 1 FROM md_marca     WHERE id = :brandId)    AS brand_known,
                   EXISTS(SELECT 1 FROM md_tipo_iva  WHERE id = :taxRateId)  AS tax_rate_known
            """;

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public JdbcMasterdataReplicaRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public MasterdataVerification verify(MasterdataRefs refs) {
        var params = new MapSqlParameterSource()
                .addValue("categoryId", refs.categoryId())
                .addValue("brandId", refs.brandId())
                .addValue("taxRateId", refs.taxRateId());
        return jdbcTemplate.queryForObject(VERIFY_SQL, params, (rs, _) -> new MasterdataVerification(
                rs.getBoolean("category_known"),
                rs.getBoolean("brand_known"),
                rs.getBoolean("tax_rate_known")));
    }
}
