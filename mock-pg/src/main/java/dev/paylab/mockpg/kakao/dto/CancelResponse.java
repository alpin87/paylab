package dev.paylab.mockpg.kakao.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import dev.paylab.mockpg.kakao.domain.KakaoPayment;

// 금액 객체 4종이 모두 같은 하위 키를 쓴다. 의미만 다르다:
// amount 원 결제 · approved_cancel_amount 이번 취소분 · canceled_amount 누계 · cancel_available_amount 잔여.
// aid 는 공식 샘플 JSON 에는 빠져 있지만 필드 표에는 있어 표를 따랐다 (kakao/GUIDE.md 문서 오류 1번).
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CancelResponse(
        String aid,
        String tid,
        String cid,
        String status,
        @JsonProperty("partner_order_id") String partnerOrderId,
        @JsonProperty("partner_user_id") String partnerUserId,
        @JsonProperty("payment_method_type") String paymentMethodType,
        Amount amount,
        @JsonProperty("approved_cancel_amount") Amount approvedCancelAmount,
        @JsonProperty("canceled_amount") Amount canceledAmount,
        @JsonProperty("cancel_available_amount") Amount cancelAvailableAmount,
        @JsonProperty("item_name") String itemName,
        int quantity,
        @JsonProperty("created_at") String createdAt,
        @JsonProperty("approved_at") String approvedAt,
        @JsonProperty("canceled_at") String canceledAt
) {

    public static CancelResponse from(KakaoPayment payment) {
        var lastCancel = payment.lastAction();
        Amount thisCancel = Amount.of(lastCancel.amount(), lastCancel.taxFree(), lastCancel.vat());
        return new CancelResponse(
                payment.lastAid(), payment.tid(), payment.cid(), payment.status().name(),
                payment.partnerOrderId(), payment.partnerUserId(), payment.paymentMethodType(),
                Amount.of(payment.totalAmount(), payment.taxFreeAmount(), payment.vatAmount()),
                thisCancel,
                Amount.of(payment.canceledAmount(), payment.canceledTaxFreeAmount(), payment.canceledVatAmount()),
                Amount.remaining(payment.totalAmount(), payment.taxFreeAmount(), payment.vatAmount(),
                        payment.canceledAmount(), payment.canceledTaxFreeAmount(), payment.canceledVatAmount()),
                payment.itemName(), payment.quantity(),
                KakaoDateTime.format(payment.createdAt()),
                KakaoDateTime.format(payment.approvedAt()),
                KakaoDateTime.format(payment.canceledAt()));
    }
}
