package dev.paylab.mockpg.toss.dto;

public record CancelRequest(String cancelReason, Long cancelAmount) {
}
