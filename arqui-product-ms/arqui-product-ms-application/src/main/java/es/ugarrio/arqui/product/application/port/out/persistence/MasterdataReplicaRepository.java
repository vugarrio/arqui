package es.ugarrio.arqui.product.application.port.out.persistence;

import es.ugarrio.arqui.product.domain.model.MasterdataRefs;
import es.ugarrio.arqui.product.domain.model.MasterdataVerification;

/**
 * Port out de consulta de las réplicas locales de masterdata (md_categoria, md_marca,
 * md_tipo_iva). Nunca llama al servicio de masterdata (fase futura): masterdata jamás en
 * camino crítico (driver).
 * Adapter: JpaMasterdataReplicaRepository (infrastructure).
 */
public interface MasterdataReplicaRepository {

    MasterdataVerification verify(MasterdataRefs refs);
}
