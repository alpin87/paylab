package dev.paylab.mockpg.kakao.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import dev.paylab.mockpg.kakao.domain.KakaoPayment;

// 승인 응답에는 status 가 없다 (규격 확인 — cancel·order 에만 있다).
// sid 는 정기결제 CID 로 요청했을 때만 발급되므로 단건에서는 내려가지 않는다.
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApproveResponse(
        String aid,
        String tid,
        String cid,
        String sid,
        @JsonProperty("partner_order_id") String partnerOrderId,
        @JsonProperty("partner_user_id") String partnerUserId,
        @JsonProperty("payment_method_type") String paymentMethodType,
        Amount amount,
        @JsonProperty("card_info") CardInfo cardInfo,
        @JsonProperty("item_name") String itemName,
        int quantity,
        @JsonProperty("created_at") String createdAt,
        @JsonProperty("approved_at") String approvedAt
) {

    public static ApproveResponse from(KakaoPayment payment) {
        return new ApproveResponse(
                payment.lastAid(), payment.tid(), payment.cid(), null,
                payment.partnerOrderId(), payment.partnerUserId(), payment.paymentMethodType(),
                Amount.of(payment.totalAmount(), payment.taxFreeAmount(), payment.vatAmount()),
                "CARD".equals(payment.paymentMethodType()) ? CardInfo.mockCard() : null,
                payment.itemName(), payment.quantity(),
                KakaoDateTime.format(payment.createdAt()),
                KakaoDateTime.format(payment.approvedAt()));
    }
}
