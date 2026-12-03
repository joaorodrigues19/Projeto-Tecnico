package com.desafio.payments.payment.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Somente sandbox: força o resultado devolvido pelo gateway na criação")
public enum SimulatedStatus {
    APPROVED,
    DECLINED,
    FAILED;

    public String gatewayValue() {
        return name().toLowerCase();
    }
}
