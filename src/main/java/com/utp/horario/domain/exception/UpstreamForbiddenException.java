package com.utp.horario.domain.exception;

/**
 * Excepción de dominio para respuestas 403 de un upstream (PAO/Portal): la sesión
 * es válida, pero el recurso puntual no está autorizado para este solicitante.
 *
 * <p>Se traduce a HTTP 403 Forbidden en el
 * {@code com.utp.horario.presentation.exception.GlobalExceptionHandler}. Nunca debe
 * confundirse con {@link AuthenticationException} (401): un 403 de recurso no
 * significa sesión expirada y no debe provocar cierre de sesión en el cliente.</p>
 */
public class UpstreamForbiddenException extends RuntimeException {

    public UpstreamForbiddenException(String message) {
        super(message);
    }

    public UpstreamForbiddenException(String message, Throwable cause) {
        super(message, cause);
    }
}
