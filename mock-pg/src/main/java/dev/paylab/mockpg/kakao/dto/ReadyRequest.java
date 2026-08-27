package dev.paylab.mockpg.kakao.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record ReadyRequest(
        String cid,
        @JsonProperty("partner_order_id") String partnerOrderId,
        @JsonProperty("partner_user_id") String partnerUserId,
        @JsonProperty("item_name") String itemName,
        @JsonProperty("total_amount") Long totalAmount
) {
}
