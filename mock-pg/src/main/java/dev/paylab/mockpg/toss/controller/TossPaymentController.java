package dev.paylab.mockpg.toss.controller;

import dev.paylab.mockpg.toss.domain.Payment;
import dev.paylab.mockpg.toss.dto.CancelRequest;
import dev.paylab.mockpg.toss.dto.ConfirmRequest;
import dev.paylab.mockpg.toss.error.TossErrorCode;
import dev.paylab.mockpg.toss.error.TossException;
import dev.paylab.mockpg.toss.service.TossPaymentService;
import dev.paylab.mockpg.toss.service.TossWebhookDispatcher;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

// 경로는 실제 토스페이먼츠와 동일하게 유지한다. 목을 쓰는 클라이언트가
// base URL 만 바꾸면 되게 하는 것이 이 서버의 존재 이유다.
@RestController
public class TossPaymentController {

    private final TossPaymentService service;
    private final TossWebhookDispatcher webhookDispatcher;

    public TossPaymentController(TossPaymentService service, TossWebhookDispatcher webhookDispatcher) {
        this.service = service;
        this.webhookDispatcher = webhookDispatcher;
    }

    @PostMapping("/v1/payments/confirm")
    public Payment confirm(@RequestBody ConfirmRequest request) {
        if (request.paymentKey() == null || request.orderId() == null
                || request.amount() == null || request.amount() <= 0) {
            throw new TossException(TossErrorCode.INVALID_REQUEST);
        }
        Payment payment = service.confirm(request.paymentKey(), request.orderId(), request.amount());
        webhookDispatcher.paymentChanged(payment);
        return payment;
    }

    @PostMapping("/v1/payments/{paymentKey}/cancel")
    public Payment cancel(@PathVariable String paymentKey, @RequestBody CancelRequest request) {
        if (request.cancelReason() == null || request.cancelReason().isBlank()) {
            throw new TossException(TossErrorCode.INVALID_REQUEST);
        }
        Payment payment = service.cancel(paymentKey, request.cancelReason(), request.cancelAmount());
        webhookDispatcher.paymentChanged(payment);
        return payment;
    }

    @GetMapping("/v1/payments/{paymentKey}")
    public Payment findByPaymentKey(@PathVariable String paymentKey) {
        return service.findByPaymentKey(paymentKey);
    }

    @GetMapping("/v1/payments/orders/{orderId}")
    public Payment findByOrderId(@PathVariable String orderId) {
        return service.findByOrderId(orderId);
    }
}
