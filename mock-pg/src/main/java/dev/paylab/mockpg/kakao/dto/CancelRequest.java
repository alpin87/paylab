package dev.paylab.mockpg.kakao.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

// cancel_vat_amount 미전송 시 (취소금액 − 취소비과세)/11 반올림으로 자동계산한다.
public record CancelRequest(
        String cid,
        String tid,
        @JsonProperty("cancel_amount") Long cancelAmount,
        @JsonProperty("cancel_tax_free_amount") Long cancelTaxFreeAmount,
        @JsonProperty("cancel_vat_amount") Long cancelVatAmount
) {
}
