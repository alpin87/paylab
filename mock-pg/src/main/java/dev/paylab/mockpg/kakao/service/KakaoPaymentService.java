package dev.paylab.mockpg.kakao.service;

import dev.paylab.mockpg.common.concurrent.KeyedLock;
import dev.paylab.mockpg.kakao.domain.KakaoPayment;
import dev.paylab.mockpg.kakao.domain.KakaoPaymentStatus;
import dev.paylab.mockpg.kakao.domain.RedirectUrls;
import dev.paylab.mockpg.kakao.dto.Amount;
import dev.paylab.mockpg.kakao.error.KakaoErrorCode;
import dev.paylab.mockpg.kakao.error.KakaoException;
import dev.paylab.mockpg.kakao.repository.KakaoPaymentRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

// 승인·취소 규칙을 담당한다. 같은 tid 의 읽기-검증-쓰기는 KeyedLock 으로 직렬화한다.
@Service
public class KakaoPaymentService {

    private static final Logger log = LoggerFactory.getLogger("flow");

    private final KakaoPaymentRepository repository;
    private final KeyedLock lock;
    private final Clock clock;

    public KakaoPaymentService(KakaoPaymentRepository repository, KeyedLock lock, Clock clock) {
        this.repository = repository;
        this.lock = lock;
        this.clock = clock;
    }

    public KakaoPayment ready(String cid, String partnerOrderId, String partnerUserId, String itemName,
                              int quantity, long totalAmount, long taxFreeAmount, Long vatAmount,
                              String paymentMethodType, RedirectUrls redirectUrls) {
        long vat = vatAmount == null ? Amount.autoVat(totalAmount, taxFreeAmount) : vatAmount;
        String tid = newId("T");
        KakaoPayment payment = new KakaoPayment(tid, cid, partnerOrderId, partnerUserId, itemName, quantity,
                paymentMethodType, totalAmount, taxFreeAmount, vat, 0, 0, 0,
                KakaoPaymentStatus.READY, OffsetDateTime.now(clock), null, null, List.of(), redirectUrls);
        // tid 를 방금 만들었으므로 경합 상대가 없다 — 락 없이 저장한다
        repository.save(payment);
        log.info("[kakao]   준비 tid={} orderId={} amount={} → READY (사용자 승인 대기)",
                tid, partnerOrderId, totalAmount);
        return payment;
    }

    public KakaoPayment approve(String cid, String tid, String partnerOrderId, String partnerUserId,
                                String pgToken, Long totalAmount) {
        if (pgToken == null || pgToken.isBlank()) {
            throw new KakaoException(KakaoErrorCode.INVALID_REQUEST);
        }
        lock.lock(tid);
        try {
            KakaoPayment existing = repository.findByTid(tid).orElse(null);
            if (existing != null && !existing.cid().equals(cid)) {
                throw new KakaoException(KakaoErrorCode.INVALID_CID);
            }
            // 없는 tid·재승인·주문 불일치·금액 불일치 모두 승인 실패(-780)로 묶인다 —
            // 규격상 승인 경로의 실패 코드다. total_amount 는 선택이지만 보내면 ready 와 같아야 한다.
            if (existing == null
                    || existing.status() != KakaoPaymentStatus.READY
                    || !existing.partnerOrderId().equals(partnerOrderId)
                    || !existing.partnerUserId().equals(partnerUserId)
                    || (totalAmount != null && totalAmount != existing.totalAmount())) {
                throw new KakaoException(KakaoErrorCode.APPROVAL_FAILURE);
            }
            KakaoPayment approved = existing.approve(newId("A"), OffsetDateTime.now(clock));
            repository.save(approved);
            log.info("[kakao]   승인 tid={} aid={} → {}",
                    tid, approved.lastAid(), approved.status());
            return approved;
        } finally {
            lock.unlock(tid);
        }
    }

    public KakaoPayment cancel(String cid, String tid, long cancelAmount, long taxFree, Long explicitVat) {
        lock.lock(tid);
        try {
            KakaoPayment existing = repository.findByTid(tid).orElse(null);
            if (existing != null && !existing.cid().equals(cid)) {
                throw new KakaoException(KakaoErrorCode.INVALID_CID);
            }
            // 없는 tid(원거래없음)·미승인·전액취소된 건은 취소 실패(-781)
            if (existing == null
                    || existing.status() == KakaoPaymentStatus.READY
                    || existing.status() == KakaoPaymentStatus.CANCEL_PAYMENT
                    || cancelAmount <= 0) {
                throw new KakaoException(KakaoErrorCode.CANCEL_FAILURE);
            }
            // 취소의 금액 구성은 원 결제 구성의 부분집합이어야 한다.
            // 비과세분과 과세분을 각각 잔여 한도와 대조한다 — 총액만 보면
            // "잔여 1000원인데 비과세가 2000원" 같은 설명 불가능한 상태가 통과한다.
            long remainingTaxFree = existing.taxFreeAmount() - existing.canceledTaxFreeAmount();
            long remainingTaxable = (existing.totalAmount() - existing.taxFreeAmount())
                    - (existing.canceledAmount() - existing.canceledTaxFreeAmount());
            if (taxFree > remainingTaxFree || cancelAmount - taxFree > remainingTaxable) {
                throw new KakaoException(KakaoErrorCode.CANCEL_FAILURE);
            }
            // 부가세도 같은 부분집합 규칙 안에 둔다. 잔여만 보면 "취소 100원인데 부가세 909원"
            // 같은 값이 통과해, 총액을 넘는 하위키가 vat 축으로 되살아난다.
            long remainingVat = existing.vatAmount() - existing.canceledVatAmount();
            boolean lastCancel = existing.canceledAmount() + cancelAmount == existing.totalAmount();
            long vat;
            if (explicitVat == null) {
                // 자동계산은 반올림 때문에 잔여를 넘거나 모자랄 수 있다(500원씩 20회면 900 vs 909).
                // 목의 편의 계산이 요청을 거절하게 두지 않고, 전액 취소가 확정되는 마지막 건에서
                // 잔여를 모두 실어 누계가 원 결제 부가세와 일치하게 맞춘다.
                vat = lastCancel ? remainingVat : Math.min(Amount.autoVat(cancelAmount, taxFree), remainingVat);
            } else {
                if (explicitVat < 0 || explicitVat > remainingVat || explicitVat > cancelAmount - taxFree) {
                    throw new KakaoException(KakaoErrorCode.CANCEL_FAILURE);
                }
                vat = explicitVat;
            }
            KakaoPayment canceled =
                    existing.cancel(newId("A"), cancelAmount, taxFree, vat, OffsetDateTime.now(clock));
            repository.save(canceled);
            log.info("[kakao]   취소 tid={} amount={} → {} (취소가능 {})",
                    tid, cancelAmount, canceled.status(), canceled.cancelableAmount());
            return canceled;
        } finally {
            lock.unlock(tid);
        }
    }

    public KakaoPayment findByTid(String cid, String tid) {
        KakaoPayment payment = repository.findByTid(tid)
                .orElseThrow(() -> new KakaoException(KakaoErrorCode.NOT_FOUND_TID));
        // 남의 cid 로 남의 결제를 들여다볼 수 없다
        if (!payment.cid().equals(cid)) {
            throw new KakaoException(KakaoErrorCode.INVALID_CID);
        }
        return payment;
    }

    // tid·aid 모두 규격상 20자다
    private String newId(String prefix) {
        return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 19).toUpperCase();
    }
}
