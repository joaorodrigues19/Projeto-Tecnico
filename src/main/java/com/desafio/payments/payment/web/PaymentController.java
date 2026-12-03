package com.desafio.payments.payment.web;

import com.desafio.payments.common.error.InvalidRequestException;
import com.desafio.payments.common.web.PageResponse;
import com.desafio.payments.payment.domain.Payment;
import com.desafio.payments.payment.domain.PaymentMethod;
import com.desafio.payments.payment.domain.PaymentStatus;
import com.desafio.payments.payment.service.PaymentService;
import com.desafio.payments.payment.web.dto.ActionRequest;
import com.desafio.payments.payment.web.dto.CreatePaymentRequest;
import com.desafio.payments.payment.web.dto.PaymentResponse;
import com.desafio.payments.payment.web.dto.StatusHistoryResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/payments")
@Tag(name = "Pagamentos", description = "Criação, consulta e ciclo de vida dos pagamentos")
public class PaymentController {

    static final String IDEMPOTENCY_HEADER = "Idempotency-Key";
    private static final int MAX_PAGE_SIZE = 100;

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping
    @Operation(
            summary = "Cria um pagamento",
            description = """
                    Valida os dados, salva o pagamento como PENDING e o envia ao Gateway Juntos Se Faz (staging).
                    O status final depende da resposta do gateway. Para PIX, a resposta traz o `pixCode`.

                    Envie o cabeçalho `Idempotency-Key` para poder repetir a requisição com segurança:
                    a mesma chave com os mesmos dados devolve o pagamento já criado (HTTP 200), sem cobrar de novo.

                    Se o gateway falhar, o pagamento fica FAILED e a resposta é 502/503 com o `paymentId`,
                    que pode ser reenviado em `POST /api/v1/payments/{id}/retry`.""",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(
                            schema = @Schema(implementation = CreatePaymentRequest.class),
                            examples = {
                                    @ExampleObject(name = "Pix aprovado (sandbox)", value = """
                                            {
                                              "amount": 149.90,
                                              "currency": "BRL",
                                              "method": "PIX",
                                              "description": "Curso online de Java",
                                              "customer": { "name": "Maria Silva", "email": "maria.silva@example.com" },
                                              "orderReference": "PEDIDO-1001",
                                              "simulatedStatus": "APPROVED"
                                            }"""),
                                    @ExampleObject(name = "Pix pendente", value = """
                                            {
                                              "amount": 59.90,
                                              "method": "PIX",
                                              "description": "E-book de Spring Boot",
                                              "customer": { "name": "João Souza", "email": "joao@example.com" },
                                              "orderReference": "PEDIDO-1002"
                                            }"""),
                                    @ExampleObject(name = "Cartão recusado (sandbox)", value = """
                                            {
                                              "amount": 320.00,
                                              "method": "CREDIT_CARD",
                                              "description": "Assinatura anual",
                                              "customer": { "name": "Ana Lima", "email": "ana@example.com" },
                                              "simulatedStatus": "DECLINED"
                                            }""")
                            })))
    @ApiResponse(responseCode = "201", description = "Pagamento criado e processado pelo gateway",
            content = @Content(schema = @Schema(implementation = PaymentResponse.class), examples = @ExampleObject(value = """
                    {
                      "id": "3f6c1a52-8d7e-4c1b-9a8e-2b5f0d4e7c11",
                      "gatewayPaymentId": "payments_0123456789abcdef",
                      "status": "APPROVED",
                      "amount": 149.90,
                      "currency": "BRL",
                      "method": "PIX",
                      "description": "Curso online de Java",
                      "customer": { "name": "Maria Silva", "email": "maria.silva@example.com" },
                      "orderReference": "PEDIDO-1001",
                      "pixCode": "00020126580014br.gov.bcb.pix...",
                      "createdAt": "2026-12-03T23:10:00Z",
                      "updatedAt": "2026-12-03T23:10:01Z"
                    }""")))
    @ApiResponse(responseCode = "200", description = "Repetição idempotente: devolve o pagamento já criado com a mesma Idempotency-Key",
            content = @Content(schema = @Schema(implementation = PaymentResponse.class)))
    @ApiResponse(responseCode = "400", description = "Dados inválidos",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class),
                    examples = @ExampleObject(value = """
                            {
                              "type": "about:blank",
                              "title": "Dados inválidos",
                              "status": 400,
                              "detail": "Um ou mais campos são inválidos",
                              "instance": "/api/v1/payments",
                              "errors": [
                                { "field": "amount", "message": "deve ser maior ou igual a 0.01" },
                                { "field": "customer.email", "message": "deve ser um e-mail válido" }
                              ]
                            }""")))
    @ApiResponse(responseCode = "401", description = "X-API-Key ausente ou inválida",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Idempotency-Key reutilizada com dados diferentes",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "502", description = "Gateway recusou a requisição ou respondeu de forma inválida. O pagamento fica FAILED.",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class),
                    examples = @ExampleObject(value = """
                            {
                              "type": "about:blank",
                              "title": "Falha no gateway de pagamento",
                              "status": 502,
                              "detail": "Gateway recusou o token de acesso (HTTP 401)",
                              "instance": "/api/v1/payments",
                              "paymentId": "3f6c1a52-8d7e-4c1b-9a8e-2b5f0d4e7c11",
                              "paymentStatus": "FAILED",
                              "gatewayError": "AUTHENTICATION",
                              "retryable": false
                            }""")))
    @ApiResponse(responseCode = "503", description = "Gateway indisponível, lento ou com limite de requisições excedido. O pagamento fica FAILED e pode ser reenviado.",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<PaymentResponse> create(
            @Valid @RequestBody CreatePaymentRequest request,
            @Parameter(in = ParameterIn.HEADER,
                    description = "Chave única por tentativa de pagamento (8 a 100 caracteres). Recomendado: um UUID.",
                    example = "7b1f9c2e-4a0d-4c3b-8f1e-9d2a6b5c4e3f")
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) String idempotencyKey) {

        String key = normalizeIdempotencyKey(idempotencyKey);
        PaymentService.CreateResult result = paymentService.create(request, key);
        PaymentResponse body = PaymentResponse.from(result.payment());

        if (result.replayed()) {
            return ResponseEntity.ok().header("Idempotent-Replayed", "true").body(body);
        }
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(body.id())
                .toUri();
        return ResponseEntity.created(location).body(body);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consulta um pagamento pelo ID")
    @ApiResponse(responseCode = "200", description = "Pagamento encontrado",
            content = @Content(schema = @Schema(implementation = PaymentResponse.class)))
    @ApiResponse(responseCode = "400", description = "ID não é um UUID válido",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "X-API-Key ausente ou inválida",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Pagamento não encontrado",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class),
                    examples = @ExampleObject(value = """
                            {
                              "type": "about:blank",
                              "title": "Pagamento não encontrado",
                              "status": 404,
                              "detail": "Pagamento 3f6c1a52-8d7e-4c1b-9a8e-2b5f0d4e7c11 não encontrado",
                              "instance": "/api/v1/payments/3f6c1a52-8d7e-4c1b-9a8e-2b5f0d4e7c11"
                            }""")))
    public PaymentResponse get(
            @Parameter(description = "ID do pagamento", example = "3f6c1a52-8d7e-4c1b-9a8e-2b5f0d4e7c11")
            @PathVariable UUID id) {
        return PaymentResponse.from(paymentService.findById(id));
    }

    @GetMapping
    @Operation(summary = "Lista pagamentos com filtros e paginação",
            description = "Resultados ordenados do mais recente para o mais antigo. Todos os filtros são opcionais.")
    @ApiResponse(responseCode = "200", description = "Página de pagamentos")
    @ApiResponse(responseCode = "400", description = "Filtro ou paginação inválidos",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "X-API-Key ausente ou inválida",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    public PageResponse<PaymentResponse> list(
            @Parameter(description = "Filtra por status") @RequestParam(required = false) PaymentStatus status,
            @Parameter(description = "Filtra por método") @RequestParam(required = false) PaymentMethod method,
            @Parameter(description = "Filtra pelo e-mail do cliente", example = "maria.silva@example.com")
            @RequestParam(required = false) String customerEmail,
            @Parameter(description = "Criados a partir deste instante (ISO-8601, UTC)", example = "2026-12-01T00:00:00Z")
            @RequestParam(required = false) Instant from,
            @Parameter(description = "Criados antes deste instante (ISO-8601, UTC)", example = "2026-12-31T23:59:59Z")
            @RequestParam(required = false) Instant to,
            @Parameter(description = "Página, começando em 0", example = "0")
            @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Itens por página (1 a 100)", example = "20")
            @RequestParam(defaultValue = "20") int size) {

        if (page < 0) {
            throw new InvalidRequestException("page", "deve ser maior ou igual a 0");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidRequestException("size", "deve estar entre 1 e " + MAX_PAGE_SIZE);
        }
        if (from != null && to != null && !from.isBefore(to)) {
            throw new InvalidRequestException("from", "deve ser anterior a 'to'");
        }

        Page<Payment> result = paymentService.search(status, method, customerEmail, from, to,
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        return PageResponse.from(result, PaymentResponse::from);
    }

    @GetMapping("/{id}/history")
    @Operation(summary = "Histórico de mudanças de status de um pagamento")
    @ApiResponse(responseCode = "200", description = "Histórico em ordem cronológica")
    @ApiResponse(responseCode = "401", description = "X-API-Key ausente ou inválida",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Pagamento não encontrado",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    public List<StatusHistoryResponse> history(@PathVariable UUID id) {
        return paymentService.history(id).stream().map(StatusHistoryResponse::from).toList();
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancela um pagamento PENDING",
            description = "Só pagamentos PENDING podem ser cancelados. A ação é confirmada no gateway antes de mudar o status.")
    @ApiResponse(responseCode = "200", description = "Pagamento cancelado",
            content = @Content(schema = @Schema(implementation = PaymentResponse.class)))
    @ApiResponse(responseCode = "401", description = "X-API-Key ausente ou inválida",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Pagamento não encontrado",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "O status atual não permite cancelamento",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class),
                    examples = @ExampleObject(value = """
                            {
                              "type": "about:blank",
                              "title": "Transição de status inválida",
                              "status": 409,
                              "detail": "Pagamento com status APPROVED não pode passar para CANCELLED",
                              "instance": "/api/v1/payments/3f6c1a52-8d7e-4c1b-9a8e-2b5f0d4e7c11/cancel",
                              "currentStatus": "APPROVED",
                              "targetStatus": "CANCELLED",
                              "allowedTransitions": ["REFUNDED"]
                            }""")))
    @ApiResponse(responseCode = "502", description = "Gateway recusou a ação; o status não foi alterado",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "503", description = "Gateway indisponível; o status não foi alterado",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    public PaymentResponse cancel(@PathVariable UUID id,
                                  @Valid @RequestBody(required = false) ActionRequest request) {
        return PaymentResponse.from(paymentService.cancel(id, request == null ? null : request.reason()));
    }

    @PostMapping("/{id}/refund")
    @Operation(summary = "Estorna um pagamento APPROVED",
            description = "Só pagamentos APPROVED podem ser estornados. A ação é confirmada no gateway antes de mudar o status.")
    @ApiResponse(responseCode = "200", description = "Pagamento estornado",
            content = @Content(schema = @Schema(implementation = PaymentResponse.class)))
    @ApiResponse(responseCode = "401", description = "X-API-Key ausente ou inválida",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Pagamento não encontrado",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "O status atual não permite estorno",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "502", description = "Gateway recusou a ação; o status não foi alterado",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "503", description = "Gateway indisponível; o status não foi alterado",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    public PaymentResponse refund(@PathVariable UUID id,
                                  @Valid @RequestBody(required = false) ActionRequest request) {
        return PaymentResponse.from(paymentService.refund(id, request == null ? null : request.reason()));
    }

    @PostMapping("/{id}/retry")
    @Operation(summary = "Reenvia ao gateway um pagamento FAILED",
            description = "Usado quando a criação falhou por erro de integração (timeout, gateway fora do ar etc.).")
    @ApiResponse(responseCode = "200", description = "Pagamento reenviado e processado",
            content = @Content(schema = @Schema(implementation = PaymentResponse.class)))
    @ApiResponse(responseCode = "401", description = "X-API-Key ausente ou inválida",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Pagamento não encontrado",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Só pagamentos FAILED podem ser reenviados",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "502", description = "Gateway falhou de novo; o pagamento continua FAILED",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "503", description = "Gateway indisponível; o pagamento continua FAILED",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    public PaymentResponse retry(@PathVariable UUID id) {
        return PaymentResponse.from(paymentService.retry(id));
    }

    private static String normalizeIdempotencyKey(String key) {
        if (key == null) {
            return null;
        }
        String trimmed = key.trim();
        if (trimmed.length() < 8 || trimmed.length() > 100) {
            throw new InvalidRequestException(IDEMPOTENCY_HEADER, "deve ter entre 8 e 100 caracteres");
        }
        if (!trimmed.matches("^[A-Za-z0-9_\\-:.]+$")) {
            throw new InvalidRequestException(IDEMPOTENCY_HEADER, "aceita apenas letras, números e - _ : .");
        }
        return trimmed;
    }
}
