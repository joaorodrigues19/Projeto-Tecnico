package com.desafio.payments.common.error;

/**
 * Erro de validação de um parâmetro que não vem do corpo JSON (cabeçalho, query).
 */
public class InvalidRequestException extends RuntimeException {

    private final String field;

    public InvalidRequestException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
