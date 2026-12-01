package es.ugarrio.arqui.product.infrastructure.persistence.adapter;

import es.ugarrio.arqui.product.application.port.out.persistence.MasterdataReplicaRepository;
import es.ugarrio.arqui.product.domain.model.MasterdataRefs;
import es.ugarrio.arqui.product.domain.model.MasterdataVerification;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Resuelve las referencias de masterdata contra las réplicas locales (md_categoria,
 * md_marca, md_tipo_iva) de productdb. Nunca llama al servicio de masterdata (fase
 * futura): masterdata jamás en camino crítico (driver). Un solo roundtrip con tres EXISTS.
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

    private final JdbcClient jdbcClient;

    public JdbcMasterdataReplicaRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public MasterdataVerification verify(MasterdataRefs refs) {
        return jdbcClient.sql(VERIFY_SQL)
                .param("categoryId", refs.categoryId())
                .param("brandId", refs.brandId())
                .param("taxRateId", refs.taxRateId())
                .query((rs, _) -> new MasterdataVerification(
                        rs.getBoolean("category_known"),
                        rs.getBoolean("brand_known"),
                        rs.getBoolean("tax_rate_known")))
                .single();
    }
}
