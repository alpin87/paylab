package dev.paylab.mockpg.kakao.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

// 규격의 필수 필드만 받는다. vat_amount 미전송 시 (총액 − 비과세)/11 반올림으로 자동계산.
// payment_method_type 은 선택이며 미지정이면 카카오머니(MONEY)로 본다.
public record ReadyRequest(
        String cid,
        @JsonProperty("partner_order_id") String partnerOrderId,
        @JsonProperty("partner_user_id") String partnerUserId,
        @JsonProperty("item_name") String itemName,
        Integer quantity,
        @JsonProperty("total_amount") Long totalAmount,
        @JsonProperty("tax_free_amount") Long taxFreeAmount,
        @JsonProperty("vat_amount") Long vatAmount,
        @JsonProperty("payment_method_type") String paymentMethodType,
        @JsonProperty("approval_url") String approvalUrl,
        @JsonProperty("cancel_url") String cancelUrl,
        @JsonProperty("fail_url") String failUrl
) {
}
