package dev.paylab.mockpg.toss.dto;

import dev.paylab.mockpg.toss.domain.FaultScenario;

public record FaultSettingsRequest(FaultScenario fault, Long delayMillis) {
}
