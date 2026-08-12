package es.ugarrio.arqui.billing.infrastructure.persistence.adapter;

import es.ugarrio.arqui.billing.application.port.out.InvoiceNumberSequence;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Numeración sin huecos (I-1, design.md §4 — la decisión con más miga). Por qué NO una
 * SEQUENCE de Postgres: las sequences no participan del rollback — un fallo tras nextval
 * deja hueco. Aquí el contador es una fila normal: el SELECT FOR UPDATE serializa la
 * emisión por serie (mismo lock pesimista que promotion usa para el límite de usos del
 * cupón) y el rollback de la transacción devuelve el número. Con el throughput de una
 * tienda de campaña, el lock es coste cero.
 *
 * DEBE ejecutarse dentro de la MISMA transacción que inserta la factura y marca el
 * evento procesado (la frontera la pone bootstrap alrededor de IssueInvoiceUseCaseImpl).
 */
@Component
public class JdbcInvoiceNumberSequence implements InvoiceNumberSequence {

    private final JdbcClient jdbcClient;

    public JdbcInvoiceNumberSequence(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public long next(String series) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException(
                    "next() exige una transacción activa: el FOR UPDATE no serializa nada sin ella "
                            + "y el rollback no devolvería el número");
        }
        // Alta perezosa de la serie (primer uso del año): idempotente por PK.
        jdbcClient.sql("INSERT INTO invoice_series (series, last_number) VALUES (:series, 0) ON CONFLICT DO NOTHING")
                .param("series", series)
                .update();

        long current = jdbcClient.sql("SELECT last_number FROM invoice_series WHERE series = :series FOR UPDATE")
                .param("series", series)
                .query(Long.class)
                .single();

        long next = current + 1;
        jdbcClient.sql("UPDATE invoice_series SET last_number = :next WHERE series = :series")
                .param("next", next)
                .param("series", series)
                .update();
        return next;
    }
}
