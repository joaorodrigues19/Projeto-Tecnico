package com.desafio.payments.payment.service;

import com.desafio.payments.gateway.GatewayClient;
import com.desafio.payments.gateway.GatewayException;
import com.desafio.payments.gateway.GatewayStatusMapper;
import com.desafio.payments.gateway.dto.GatewayPaymentRequest;
import com.desafio.payments.gateway.dto.GatewayPaymentResponse;
import com.desafio.payments.payment.domain.Payment;
import com.desafio.payments.payment.domain.PaymentMethod;
import com.desafio.payments.payment.domain.PaymentStatus;
import com.desafio.payments.payment.domain.PaymentStatusHistory;
import com.desafio.payments.payment.repository.PaymentRepository;
import com.desafio.payments.payment.repository.PaymentSpecifications;
import com.desafio.payments.payment.repository.PaymentStatusHistoryRepository;
import com.desafio.payments.payment.web.dto.CreatePaymentRequest;
import com.desafio.payments.payment.web.dto.SimulatedStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Regras de negócio dos pagamentos.
 *
 * <p>A chamada ao gateway acontece fora de transação de banco: primeiro o pagamento é salvo como
 * PENDING, depois o gateway é chamado e, por fim, o resultado é gravado. Assim uma lentidão do
 * gateway não segura conexões com o banco, e nenhum pagamento enviado fica sem registro.</p>
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final PaymentRepository paymentRepository;
    private final PaymentStatusHistoryRepository historyRepository;
    private final GatewayClient gatewayClient;
    private final TransactionTemplate tx;

    public PaymentService(PaymentRepository paymentRepository,
                          PaymentStatusHistoryRepository historyRepository,
                          GatewayClient gatewayClient,
                          PlatformTransactionManager transactionManager) {
        this.paymentRepository = paymentRepository;
        this.historyRepository = historyRepository;
        this.gatewayClient = gatewayClient;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public record CreateResult(Payment payment, boolean replayed) {
    }

    public CreateResult create(CreatePaymentRequest request, String idempotencyKey) {
        String requestHash = RequestHasher.hash(request);

        if (idempotencyKey != null) {
            var existing = paymentRepository.findByIdempotencyKey(idempotencyKey);
            if (existing.isPresent()) {
                return replay(existing.get(), requestHash);
            }
        }

        Payment payment;
        try {
            payment = tx.execute(status -> paymentRepository.saveAndFlush(Payment.create(
                    request.amount(),
                    request.currencyOrDefault(),
                    request.method(),
                    request.description(),
                    request.customer().name().trim(),
                    request.customer().email().trim().toLowerCase(),
                    request.orderReference(),
                    idempotencyKey,
                    requestHash)));
        } catch (DataIntegrityViolationException e) {
            // Duas requisições simultâneas com a mesma Idempotency-Key: a segunda cai aqui.
            if (idempotencyKey == null) {
                throw e;
            }
            Payment existing = paymentRepository.findByIdempotencyKey(idempotencyKey).orElseThrow(() -> e);
            return replay(existing, requestHash);
        }

        log.info("Pagamento {} criado como PENDING (method={}, amount={})",
                payment.getId(), payment.getMethod(), payment.getAmount());
        return new CreateResult(submitToGateway(payment, request.simulatedStatus()), false);
    }

    public Payment findById(UUID id) {
        return paymentRepository.findById(id).orElseThrow(() -> new PaymentNotFoundException(id));
    }

    public Page<Payment> search(PaymentStatus status,
                                PaymentMethod method,
                                String customerEmail,
                                Instant from,
                                Instant to,
                                Pageable pageable) {
        return paymentRepository.findAll(
                PaymentSpecifications.withFilters(status, method, customerEmail, from, to), pageable);
    }

    public List<PaymentStatusHistory> history(UUID id) {
        if (!paymentRepository.existsById(id)) {
            throw new PaymentNotFoundException(id);
        }
        return historyRepository.findByPaymentIdOrderByCreatedAtAsc(id);
    }

    public Payment cancel(UUID id, String reason) {
        return applyGatewayAction(id, PaymentStatus.CANCELLED, GatewayClient.Action.CANCEL,
                reasonOrDefault(reason, "Cancelado a pedido do cliente"));
    }

    public Payment refund(UUID id, String reason) {
        return applyGatewayAction(id, PaymentStatus.REFUNDED, GatewayClient.Action.REFUND,
                reasonOrDefault(reason, "Estorno solicitado"));
    }

    /** Reenvia ao gateway um pagamento que ficou FAILED. */
    public Payment retry(UUID id) {
        Payment payment = tx.execute(status -> {
            Payment p = findById(id);
            p.transitionTo(PaymentStatus.PENDING, "Nova tentativa solicitada");
            return paymentRepository.save(p);
        });
        log.info("Pagamento {} reenviado ao gateway", id);
        return submitToGateway(payment, null);
    }

    /**
     * Atualiza o status a partir de uma notificação do gateway (webhook).
     * Deve ser chamado dentro de uma transação.
     *
     * @return true se o status mudou
     */
    public boolean applyGatewayStatus(Payment payment, PaymentStatus target, String reason) {
        if (!payment.getStatus().canTransitionTo(target)) {
            log.warn("Webhook ignorado: pagamento {} está {} e não pode ir para {}",
                    payment.getId(), payment.getStatus(), target);
            return false;
        }
        boolean changed = payment.transitionTo(target, reason);
        paymentRepository.save(payment);
        return changed;
    }

    private Payment submitToGateway(Payment payment, SimulatedStatus simulatedStatus) {
        UUID id = payment.getId();
        GatewayPaymentResponse response;
        try {
            response = gatewayClient.createPayment(toGatewayRequest(payment, simulatedStatus));
        } catch (GatewayException e) {
            Payment failed = tx.execute(status -> {
                Payment p = findById(id);
                p.transitionTo(PaymentStatus.FAILED, e.getMessage());
                return paymentRepository.save(p);
            });
            throw new PaymentGatewayFailureException(id, failed.getStatus(), e);
        }

        return tx.execute(status -> {
            Payment p = findById(id);
            p.registerGatewayData(response.id(), response.pixCode());
            PaymentStatus gatewayStatus = GatewayStatusMapper.toPaymentStatus(response.status())
                    .orElse(PaymentStatus.PENDING);
            if (p.getStatus().canTransitionTo(gatewayStatus)) {
                p.transitionTo(gatewayStatus, "Status informado pelo gateway na criação");
            } else if (gatewayStatus != p.getStatus()) {
                log.warn("Status '{}' do gateway ignorado para o pagamento {}", response.status(), id);
            }
            return paymentRepository.save(p);
        });
    }

    private Payment applyGatewayAction(UUID id, PaymentStatus target, GatewayClient.Action action, String reason) {
        Payment current = findById(id);
        current.ensureCanTransitionTo(target);

        if (current.getGatewayPaymentId() != null) {
            try {
                gatewayClient.performAction(current.getGatewayPaymentId(), action, reason);
            } catch (GatewayException e) {
                // O status local não muda: a operação não foi confirmada pelo gateway.
                throw new PaymentGatewayFailureException(id, current.getStatus(), e);
            }
        }

        Payment updated = tx.execute(status -> {
            Payment p = findById(id);
            p.transitionTo(target, reason);
            return paymentRepository.save(p);
        });
        log.info("Pagamento {} atualizado para {}", id, target);
        return updated;
    }

    private static GatewayPaymentRequest toGatewayRequest(Payment payment, SimulatedStatus simulatedStatus) {
        return new GatewayPaymentRequest(
                payment.getAmount(),
                payment.getCurrency(),
                payment.getMethod().gatewayValue(),
                payment.getDescription(),
                payment.getId().toString(),
                payment.getCustomerName(),
                payment.getCustomerEmail(),
                simulatedStatus == null ? null : simulatedStatus.gatewayValue(),
                payment.getOrderReference() == null ? null : Map.of("order_reference", payment.getOrderReference())
        );
    }

    private static String reasonOrDefault(String reason, String fallback) {
        return reason == null || reason.isBlank() ? fallback : reason.trim();
    }

    private CreateResult replay(Payment existing, String requestHash) {
        if (!existing.getRequestHash().equals(requestHash)) {
            throw new IdempotencyConflictException();
        }
        log.info("Requisição idempotente repetida; devolvendo pagamento {}", existing.getId());
        return new CreateResult(existing, true);
    }
}
