package com.desafio.payments.webhook;

import com.desafio.payments.webhook.dto.WebhookAckResponse;
import com.desafio.payments.webhook.dto.WebhookEventRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/webhooks")
@Tag(name = "Webhooks", description = "Notificações enviadas pelo gateway de pagamento")
@Slf4j
@RequiredArgsConstructor
public class WebhookController {

    private final WebhookService webhookService;

    @PostMapping(value = "/gateway", consumes = MediaType.APPLICATION_JSON_VALUE)
    @SecurityRequirements
    @Operation(
            summary = "Recebe mudança de status do gateway",
            description = """
                    Não usa X-API-Key: a autenticidade é garantida pela assinatura HMAC-SHA256 do corpo bruto,
                    enviada em `X-Webhook-Signature: sha256=<hex>` e calculada com `WEBHOOK_SECRET`.

                    É idempotente: o mesmo `id` de evento só é aplicado uma vez (repetições retornam `DUPLICATE`).
                    Transições não permitidas (ex.: REFUNDED → APPROVED) são registradas e ignoradas (`IGNORED`).
                    Se o pagamento ainda não é conhecido (ou o status não é reconhecido), responde 409 sem gravar
                    o evento, para que o gateway reenvie mais tarde.

                    Para gerar a assinatura no terminal:
                    `printf '%s' "$BODY" | openssl dgst -sha256 -hmac "$WEBHOOK_SECRET" | sed 's/^.* //'`""",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(schema = @Schema(implementation = WebhookEventRequest.class),
                            examples = @ExampleObject(value = """
                                    {
                                      "id": "evt_20261203_0001",
                                      "type": "payment.updated",
                                      "data": { "id": "payments_0123456789abcdef", "status": "approved" }
                                    }"""))))
    @ApiResponse(responseCode = "200", description = "Evento recebido (PROCESSED, IGNORED ou DUPLICATE)",
            content = @Content(schema = @Schema(implementation = WebhookAckResponse.class)))
    @ApiResponse(responseCode = "400", description = "Corpo inválido ou campos obrigatórios ausentes",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "Assinatura ausente ou inválida",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Pagamento ainda não encontrado ou status desconhecido; evento não gravado, reenviar depois",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    public WebhookAckResponse receive(
            @RequestBody String rawBody,
            @Parameter(in = ParameterIn.HEADER, required = true, description = "sha256=<HMAC-SHA256 do corpo em hexadecimal>",
                    example = "sha256=5d41402abc4b2a76b9719d911017c592")
            @RequestHeader(value = WebhookSignatureVerifier.HEADER, required = false) String signature) {
        try {
            return webhookService.process(rawBody, signature);
        } catch (DataIntegrityViolationException e) {
            log.info("Webhook processado em paralelo por outra requisição");
            return new WebhookAckResponse(webhookService.eventIdOf(rawBody), WebhookResult.DUPLICATE);
        }
    }
}
