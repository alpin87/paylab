package dev.paylab.mockpg.kakao.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record CancelRequest(
        String cid,
        String tid,
        @JsonProperty("cancel_amount") Long cancelAmount
) {
}
