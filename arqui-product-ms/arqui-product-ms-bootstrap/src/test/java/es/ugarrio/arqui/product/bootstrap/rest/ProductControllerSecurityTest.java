package es.ugarrio.arqui.product.bootstrap.rest;

import es.ugarrio.arqui.product.application.common.PageResult;
import es.ugarrio.arqui.product.application.port.in.product.ChangePriceUseCase;
import es.ugarrio.arqui.product.application.port.in.product.CreateProductUseCase;
import es.ugarrio.arqui.product.application.port.in.product.DiscontinueProductUseCase;
import es.ugarrio.arqui.product.application.port.in.product.GetProductUseCase;
import es.ugarrio.arqui.product.application.port.in.product.GetPublishedProductUseCase;
import es.ugarrio.arqui.product.application.port.in.product.PublishProductUseCase;
import es.ugarrio.arqui.product.application.port.in.product.SearchProductsUseCase;
import es.ugarrio.arqui.product.application.port.in.product.SearchPublishedProductsUseCase;
import es.ugarrio.arqui.product.application.port.in.product.UpdateProductUseCase;
import es.ugarrio.arqui.product.application.product.result.ProductWithWarnings;
import es.ugarrio.arqui.product.bootstrap.config.SecurityConfig;
import es.ugarrio.arqui.product.domain.exception.DuplicateSkuException;
import es.ugarrio.arqui.product.domain.exception.ProductNotFoundException;
import es.ugarrio.arqui.product.domain.exception.ProductNotPublishableException;
import es.ugarrio.arqui.product.domain.model.MasterdataRefs;
import es.ugarrio.arqui.product.domain.model.Money;
import es.ugarrio.arqui.product.domain.model.Product;
import es.ugarrio.arqui.product.domain.model.ProductType;
import es.ugarrio.arqui.product.domain.model.Sku;
import es.ugarrio.arqui.product.infrastructure.rest.controller.ProductController;
import es.ugarrio.arqui.product.infrastructure.rest.controller.PublishedProductController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Slice test de las dos superficies de seguridad del contrato (design.md §5, plan de
 * tests §8): 401/403 en la superficie CMS, acceso anónimo en /published, y el mapeo de
 * errores de negocio (422 con missing[], 409 con code) a través del advice real.
 */
// La autoconfig del starter aporta el JwtAuthenticationConverter que SecurityConfig
// inyecta (fase 6); el slice @WebMvcTest no carga autoconfigs de starters custom solo
@WebMvcTest(controllers = {ProductController.class, PublishedProductController.class})
@Import({SecurityConfig.class, es.ugarrio.arqui.platform.security.ArquiSecurityAutoConfiguration.class})
class ProductControllerSecurityTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    JwtDecoder jwtDecoder; // el resource server exige un decoder; aquí se autentica con jwt() post-processor

    @MockitoBean
    CreateProductUseCase createProductUseCase;
    @MockitoBean
    UpdateProductUseCase updateProductUseCase;
    @MockitoBean
    PublishProductUseCase publishProductUseCase;
    @MockitoBean
    ChangePriceUseCase changePriceUseCase;
    @MockitoBean
    DiscontinueProductUseCase discontinueProductUseCase;
    @MockitoBean
    GetProductUseCase getProductUseCase;
    @MockitoBean
    SearchProductsUseCase searchProductsUseCase;
    @MockitoBean
    GetPublishedProductUseCase getPublishedProductUseCase;
    @MockitoBean
    SearchPublishedProductsUseCase searchPublishedProductsUseCase;

    private static final String CREATE_BODY = """
            {
              "sku": "TECL-MEC-001",
              "name": "Teclado mecánico 75%",
              "type": "PHYSICAL",
              "categoryId": "cat-001",
              "brandId": "brand-001",
              "taxRateId": "iva-general",
              "initialPriceAmount": 89.99,
              "initialPriceCurrency": "EUR"
            }""";

    // ------------------------------------------------------ superficie CMS (privada)

    @Test
    void cmsWithoutTokenIs401WithContractBody() throws Exception {
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void cmsWithTokenButWithoutAdminRoleIs403() throws Exception {
        mockMvc.perform(post("/api/products")
                        .with(jwt().jwt(j -> j.subject("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb")).authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    void createWithAdminRoleIs201WithLocation() throws Exception {
        when(createProductUseCase.execute(any()))
                .thenReturn(new ProductWithWarnings(draft(), List.of("categoría desconocida en la réplica de masterdata")));

        mockMvc.perform(post("/api/products")
                        .with(jwt().jwt(j -> j.subject("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa")).authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.startsWith("/api/products/")))
                .andExpect(jsonPath("$.product.sku").value("TECL-MEC-001"))
                .andExpect(jsonPath("$.masterdataWarnings[0]").isNotEmpty());
    }

    @Test
    void publishIncompleteProductIs422WithMissingList() throws Exception {
        when(publishProductUseCase.execute(any())).thenThrow(new ProductNotPublishableException(
                List.of("descripción", "imagen principal", "referencia de artefacto de entrega digital (I-5)")));

        mockMvc.perform(post("/api/products/{id}/publish", UUID.randomUUID())
                        .with(jwt().jwt(j -> j.subject("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa")).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PRODUCT_NOT_PUBLISHABLE"))
                .andExpect(jsonPath("$.missing.length()").value(3))
                .andExpect(jsonPath("$.missing[0]").value("descripción"));
    }

    @Test
    void duplicateSkuIs409WithStableCode() throws Exception {
        when(createProductUseCase.execute(any())).thenThrow(new DuplicateSkuException("TECL-MEC-001"));

        mockMvc.perform(post("/api/products")
                        .with(jwt().jwt(j -> j.subject("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa")).authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_SKU"));
    }

    // -------------------------------------------------- superficie pública /published

    @Test
    void publishedListingIsPublicWithoutToken() throws Exception {
        when(searchPublishedProductsUseCase.execute(any()))
                .thenReturn(new PageResult<>(List.of(), 0, 20, 0));

        mockMvc.perform(get("/api/products/published"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void publishedDetailHidesDraftsAs404() throws Exception {
        when(getPublishedProductUseCase.execute("TECL-MEC-001"))
                .thenThrow(new ProductNotFoundException("TECL-MEC-001"));

        mockMvc.perform(get("/api/products/published/{idOrSku}", "TECL-MEC-001"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));
    }

    // ------------------------------------------------------------------ helpers

    private static Product draft() {
        return Product.createDraft(Sku.of("TECL-MEC-001"), "Teclado mecánico 75%", ProductType.PHYSICAL,
                null, new MasterdataRefs("cat-999", "brand-001", "iva-general"),
                null, null, Money.of(new BigDecimal("89.99"), "EUR"),
                "admin@arqui.com", Instant.parse("2026-07-06T10:00:00Z"));
    }
}
