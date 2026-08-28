package dev.paylab.mockpg.kakao.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

// total_amount 는 선택이지만, 보내면 ready 때의 금액과 일치해야 한다 (규격 확인).
public record ApproveRequest(
        String cid,
        String tid,
        @JsonProperty("partner_order_id") String partnerOrderId,
        @JsonProperty("partner_user_id") String partnerUserId,
        @JsonProperty("pg_token") String pgToken,
        @JsonProperty("total_amount") Long totalAmount
) {
}
