package dev.paylab.mockpg.kakao.domain;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

// 카카오페이는 ready(대기) → 사용자 승인 → approve(확정)의 2단계 흐름이라
// 토스와 달리 READY 상태가 저장소에 실재한다.
// 응답 형태(snake_case·금액 객체)는 도메인이 아니라 dto 가 책임진다 — 카카오 규격은
// 필드명이 도메인 표기와 달라서, 도메인을 그대로 내보내면 규격이 깨진다.
public record KakaoPayment(
        String tid,
        String cid,
        String partnerOrderId,
        String partnerUserId,
        String itemName,
        int quantity,
        String paymentMethodType,
        long totalAmount,
        long taxFreeAmount,
        long vatAmount,
        long canceledAmount,
        long canceledTaxFreeAmount,
        long canceledVatAmount,
        KakaoPaymentStatus status,
        OffsetDateTime createdAt,
        OffsetDateTime approvedAt,
        OffsetDateTime canceledAt,
        List<PaymentAction> actions,
        RedirectUrls redirectUrls
) {

    public KakaoPayment approve(String aid, OffsetDateTime at) {
        return new KakaoPayment(tid, cid, partnerOrderId, partnerUserId, itemName, quantity,
                paymentMethodType, totalAmount, taxFreeAmount, vatAmount,
                0, 0, 0, KakaoPaymentStatus.SUCCESS_PAYMENT, createdAt, at, null,
                List.of(new PaymentAction(aid, PaymentAction.PaymentActionType.PAYMENT,
                        totalAmount, taxFreeAmount, vatAmount, at)), redirectUrls);
    }

    public KakaoPayment cancel(String aid, long amount, long taxFree, long vat, OffsetDateTime at) {
        long canceled = canceledAmount + amount;
        var history = new ArrayList<>(actions == null ? List.<PaymentAction>of() : actions);
        history.add(new PaymentAction(aid, PaymentAction.PaymentActionType.CANCEL, amount, taxFree, vat, at));
        return new KakaoPayment(tid, cid, partnerOrderId, partnerUserId, itemName, quantity,
                paymentMethodType, totalAmount, taxFreeAmount, vatAmount,
                canceled, canceledTaxFreeAmount + taxFree, canceledVatAmount + vat,
                canceled == totalAmount ? KakaoPaymentStatus.CANCEL_PAYMENT : KakaoPaymentStatus.PART_CANCEL_PAYMENT,
                createdAt, approvedAt, at, List.copyOf(history), redirectUrls);
    }

    public long cancelableAmount() {
        return totalAmount - canceledAmount;
    }

    public String lastAid() {
        return lastAction() == null ? null : lastAction().aid();
    }

    // 직전 취소로 실제 반영된 금액 구성. 응답의 approved_cancel_amount 가 이 값이어야
    // canceled_amount 누계와 어긋나지 않는다.
    public PaymentAction lastAction() {
        return actions == null || actions.isEmpty() ? null : actions.get(actions.size() - 1);
    }
}
