package es.ugarrio.arqui.product.domain.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Resultado de resolver las MasterdataRefs contra la réplica local (I-6).
 * Lo produce la application (vía su port out) y lo consume el agregado: el dominio
 * no consulta BD y queda testeable sin mocks de repositorio.
 * En borrador los desconocidos son AVISO; al publicar, carencia bloqueante.
 */
public record MasterdataVerification(boolean categoryKnown, boolean brandKnown, boolean taxRateKnown) {

    public static MasterdataVerification allKnown() {
        return new MasterdataVerification(true, true, true);
    }

    public boolean allResolved() {
        return categoryKnown && brandKnown && taxRateKnown;
    }

    public List<String> unknownRefs() {
        var unknown = new ArrayList<String>(3);
        if (!categoryKnown) {
            unknown.add("categoría desconocida en la réplica de masterdata");
        }
        if (!brandKnown) {
            unknown.add("marca desconocida en la réplica de masterdata");
        }
        if (!taxRateKnown) {
            unknown.add("tipo de IVA desconocido en la réplica de masterdata");
        }
        return List.copyOf(unknown);
    }
}
