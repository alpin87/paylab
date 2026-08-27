package dev.paylab.mockpg.toss.dto;

public record ConfirmRequest(String paymentKey, String orderId, Long amount) {
}
