package com.arqui.order.infrastructure.rest.controller;

import com.arqui.order.application.payment.command.BankCallbackCommand;
import com.arqui.order.application.port.in.payment.HandleBankCallbackUseCase;
import com.arqui.order.infrastructure.rest.payment.CachedBodyHttpServletRequest;
import com.arqui.order.infrastructure.client.payment.HmacSigner;
import com.arqui.order.infrastructure.rest.api.PaymentsApi;
import com.arqui.order.infrastructure.rest.model.BankCallbackRequest;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;

/**
 * Callback del banco (UC-07). La ruta es permitAll en la cadena JWT (el banco no lleva
 * token), pero AQUÍ se verifica el HMAC-SHA256 del body con el secreto compartido ANTES de
 * construir el comando (diseño §5). Sin firma válida → 401 desde el propio adapter;
 * referencia desconocida → 404 (la lanza el caso de uso). La idempotencia (I-13) hace
 * inocuo el reenvío.
 */
@RestController
public class PaymentsController implements PaymentsApi {

    private static final Logger log = LoggerFactory.getLogger(PaymentsController.class);

    private final HandleBankCallbackUseCase handleBankCallbackUseCase;
    private final HmacSigner hmacSigner;

    public PaymentsController(HandleBankCallbackUseCase handleBankCallbackUseCase, HmacSigner hmacSigner) {
        this.handleBankCallbackUseCase = handleBankCallbackUseCase;
        this.hmacSigner = hmacSigner;
    }

    @Override
    public ResponseEntity<Void> bankCallback(String xSignature, BankCallbackRequest request) {
        String rawBody = rawBody();
        if (!hmacSigner.verify(rawBody, xSignature)) {
            log.warn("Callback del banco con firma HMAC inválida (ref {})", request.getChargeReference());
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Firma HMAC inválida");
        }
        var command = new BankCallbackCommand(
                request.getChargeReference(),
                toOutcome(request.getOutcome()),
                request.getFailureCode(),
                Boolean.TRUE.equals(request.getRecoverable()),
                rawBody);
        handleBankCallbackUseCase.execute(command);
        return ResponseEntity.ok().build();
    }

    private static BankCallbackCommand.Outcome toOutcome(BankCallbackRequest.OutcomeEnum outcome) {
        return switch (outcome) {
            case AUTHORIZED -> BankCallbackCommand.Outcome.AUTHORIZED;
            case REJECTED -> BankCallbackCommand.Outcome.REJECTED;
        };
    }

    /** Body crudo cacheado por {@code BankCallbackBodyCachingFilter} para verificar el HMAC. */
    private static String rawBody() {
        var attributes = (ServletRequestAttributes) RequestContextHolder.currentRequestAttributes();
        HttpServletRequest request = attributes.getRequest();
        if (request instanceof CachedBodyHttpServletRequest cached) {
            return new String(cached.cachedBody(), StandardCharsets.UTF_8);
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "No se pudo leer el body para verificar HMAC");
    }
}
