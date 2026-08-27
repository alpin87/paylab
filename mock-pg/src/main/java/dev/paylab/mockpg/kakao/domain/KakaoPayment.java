package dev.paylab.mockpg.kakao.domain;

import java.time.OffsetDateTime;

// 카카오페이는 ready(대기) → 사용자 승인 → approve(확정)의 2단계 흐름이라
// 토스와 달리 READY 상태가 저장소에 실재한다.
public record KakaoPayment(
        String tid,
        String cid,
        String partnerOrderId,
        String partnerUserId,
        String itemName,
        long totalAmount,
        long canceledAmount,
        KakaoPaymentStatus status,
        OffsetDateTime createdAt,
        OffsetDateTime approvedAt,
        OffsetDateTime canceledAt
) {

    public KakaoPayment approve(OffsetDateTime at) {
        return new KakaoPayment(tid, cid, partnerOrderId, partnerUserId, itemName,
                totalAmount, 0, KakaoPaymentStatus.SUCCESS_PAYMENT, createdAt, at, null);
    }

    public KakaoPayment cancel(long amount, OffsetDateTime at) {
        long canceled = canceledAmount + amount;
        return new KakaoPayment(tid, cid, partnerOrderId, partnerUserId, itemName,
                totalAmount, canceled,
                canceled == totalAmount ? KakaoPaymentStatus.CANCEL_PAYMENT : KakaoPaymentStatus.PART_CANCEL_PAYMENT,
                createdAt, approvedAt, at);
    }

    public long cancelableAmount() {
        return totalAmount - canceledAmount;
    }
}
