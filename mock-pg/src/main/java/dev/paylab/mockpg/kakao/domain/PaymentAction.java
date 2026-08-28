package dev.paylab.mockpg.kakao.domain;

import java.time.OffsetDateTime;

// 주문조회의 payment_action_details[] 한 줄. 승인·취소마다 aid 가 새로 발급된다.
// 취소는 과세·비과세 구성까지 남긴다 — 응답의 approved_cancel_amount 가 실제 반영된 값이어야
// canceled_amount 누계와 어긋나지 않는다.
public record PaymentAction(
        String aid,
        PaymentActionType type,
        long amount,
        long taxFree,
        long vat,
        OffsetDateTime approvedAt
) {

    public enum PaymentActionType {
        PAYMENT, CANCEL, ISSUED_SID
    }
}
