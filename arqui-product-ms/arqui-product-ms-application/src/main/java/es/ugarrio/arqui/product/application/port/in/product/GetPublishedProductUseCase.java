package es.ugarrio.arqui.product.application.port.in.product;

import es.ugarrio.arqui.product.domain.model.Product;

/**
 * UC-07 (ficha web pública): por id o por SKU. Solo PUBLICADO POR CONSTRUCCIÓN —
 * este port no sabe devolver borradores ni descatalogados (responde "no existe").
 * La protección contra fugas editoriales no es un if en el controller: es la firma.
 */
public interface GetPublishedProductUseCase {
    Product execute(String idOrSku);
}
