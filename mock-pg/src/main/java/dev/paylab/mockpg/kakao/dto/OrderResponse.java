package dev.paylab.mockpg.kakao.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import dev.paylab.mockpg.kakao.domain.KakaoPayment;
import dev.paylab.mockpg.kakao.domain.PaymentAction;
import java.util.List;

// 최상위에 aid 가 없다 — payment_action_details[] 원소 안에만 있다 (규격 확인).
// approved_cancel_amount 도 없다(취소 응답 전용). 카드 정보 객체 이름은 selected_card_info.
@JsonInclude(JsonInclude.Include.NON_NULL)
public record OrderResponse(
        String tid,
        String cid,
        String status,
        @JsonProperty("partner_order_id") String partnerOrderId,
        @JsonProperty("partner_user_id") String partnerUserId,
        @JsonProperty("payment_method_type") String paymentMethodType,
        Amount amount,
        @JsonProperty("canceled_amount") Amount canceledAmount,
        @JsonProperty("cancel_available_amount") Amount cancelAvailableAmount,
        @JsonProperty("selected_card_info") SelectedCardInfo selectedCardInfo,
        @JsonProperty("item_name") String itemName,
        int quantity,
        @JsonProperty("created_at") String createdAt,
        @JsonProperty("approved_at") String approvedAt,
        @JsonProperty("payment_action_details") List<ActionDetail> paymentActionDetails
) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ActionDetail(
            String aid,
            @JsonProperty("payment_action_type") String paymentActionType,
            @JsonProperty("payment_method_type") String paymentMethodType,
            long amount,
            @JsonProperty("point_amount") long pointAmount,
            @JsonProperty("discount_amount") long discountAmount,
            @JsonProperty("green_deposit") long greenDeposit,
            @JsonProperty("approved_at") String approvedAt
    ) {
    }

    public static OrderResponse from(KakaoPayment payment) {
        List<ActionDetail> details = (payment.actions() == null ? List.<PaymentAction>of() : payment.actions())
                .stream()
                .map(action -> new ActionDetail(
                        action.aid(), action.type().name(), payment.paymentMethodType(),
                        action.amount(), 0, 0, 0, KakaoDateTime.format(action.approvedAt())))
                .toList();
        return new OrderResponse(
                payment.tid(), payment.cid(), payment.status().name(),
                payment.partnerOrderId(), payment.partnerUserId(), payment.paymentMethodType(),
                Amount.of(payment.totalAmount(), payment.taxFreeAmount(), payment.vatAmount()),
                Amount.of(payment.canceledAmount(), payment.canceledTaxFreeAmount(), payment.canceledVatAmount()),
                // 공식 샘플은 여기가 0이지만 canceled_amount 와 모순이라 계산값을 쓴다 (GUIDE 문서 오류 4번)
                Amount.remaining(payment.totalAmount(), payment.taxFreeAmount(), payment.vatAmount(),
                        payment.canceledAmount(), payment.canceledTaxFreeAmount(), payment.canceledVatAmount()),
                "CARD".equals(payment.paymentMethodType()) ? SelectedCardInfo.mockCard() : null,
                payment.itemName(), payment.quantity(),
                KakaoDateTime.format(payment.createdAt()),
                KakaoDateTime.format(payment.approvedAt()),
                details);
    }
}
