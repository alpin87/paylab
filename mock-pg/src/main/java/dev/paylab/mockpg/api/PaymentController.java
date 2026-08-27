package dev.paylab.mockpg.api;

import dev.paylab.mockpg.domain.Payment;
import dev.paylab.mockpg.domain.PaymentStore;
import dev.paylab.mockpg.domain.PgErrorCode;
import dev.paylab.mockpg.domain.PgException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PaymentController {

    public record ConfirmRequest(String paymentKey, String orderId, Long amount) {
    }

    public record CancelRequest(String cancelReason, Long cancelAmount) {
    }

    private final PaymentStore store;

    public PaymentController(PaymentStore store) {
        this.store = store;
    }

    @PostMapping("/v1/payments/confirm")
    public Payment confirm(@RequestBody ConfirmRequest request) {
        if (request.paymentKey() == null || request.orderId() == null
                || request.amount() == null || request.amount() <= 0) {
            throw new PgException(PgErrorCode.INVALID_REQUEST);
        }
        return store.confirm(request.paymentKey(), request.orderId(), request.amount());
    }

    @PostMapping("/v1/payments/{paymentKey}/cancel")
    public Payment cancel(@PathVariable String paymentKey, @RequestBody CancelRequest request) {
        if (request.cancelReason() == null || request.cancelReason().isBlank()) {
            throw new PgException(PgErrorCode.INVALID_REQUEST);
        }
        return store.cancel(paymentKey, request.cancelReason(), request.cancelAmount());
    }

    @GetMapping("/v1/payments/{paymentKey}")
    public Payment findByPaymentKey(@PathVariable String paymentKey) {
        return store.findByPaymentKey(paymentKey)
                .orElseThrow(() -> new PgException(PgErrorCode.NOT_FOUND_PAYMENT));
    }

    @GetMapping("/v1/payments/orders/{orderId}")
    public Payment findByOrderId(@PathVariable String orderId) {
        return store.findByOrderId(orderId)
                .orElseThrow(() -> new PgException(PgErrorCode.NOT_FOUND_PAYMENT));
    }
}
