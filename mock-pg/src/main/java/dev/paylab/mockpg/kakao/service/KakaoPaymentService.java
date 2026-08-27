package dev.paylab.mockpg.kakao.service;

import dev.paylab.mockpg.kakao.domain.KakaoPayment;
import dev.paylab.mockpg.kakao.domain.KakaoPaymentStatus;
import dev.paylab.mockpg.kakao.error.KakaoErrorCode;
import dev.paylab.mockpg.kakao.error.KakaoException;
import dev.paylab.mockpg.kakao.repository.KakaoPaymentRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class KakaoPaymentService {

    private final KakaoPaymentRepository repository;
    private final Clock clock;

    public KakaoPaymentService(KakaoPaymentRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public KakaoPayment ready(String cid, String partnerOrderId, String partnerUserId,
                              String itemName, long totalAmount) {
        String tid = "T" + UUID.randomUUID().toString().replace("-", "").substring(0, 19);
        return repository.compute(tid, (key, existing) ->
                new KakaoPayment(key, cid, partnerOrderId, partnerUserId, itemName,
                        totalAmount, 0, KakaoPaymentStatus.READY, OffsetDateTime.now(clock), null, null));
    }

    public KakaoPayment approve(String tid, String partnerOrderId, String partnerUserId, String pgToken) {
        if (pgToken == null || pgToken.isBlank()) {
            throw new KakaoException(KakaoErrorCode.INVALID_REQUEST);
        }
        return repository.compute(tid, (key, existing) -> {
            if (existing == null) {
                throw new KakaoException(KakaoErrorCode.NOT_FOUND_TID);
            }
            if (existing.status() != KakaoPaymentStatus.READY
                    || !existing.partnerOrderId().equals(partnerOrderId)
                    || !existing.partnerUserId().equals(partnerUserId)) {
                throw new KakaoException(KakaoErrorCode.APPROVAL_FAILURE);
            }
            return existing.approve(OffsetDateTime.now(clock));
        });
    }

    public KakaoPayment cancel(String tid, long cancelAmount) {
        return repository.compute(tid, (key, existing) -> {
            if (existing == null) {
                throw new KakaoException(KakaoErrorCode.NOT_FOUND_TID);
            }
            if (existing.status() == KakaoPaymentStatus.READY
                    || existing.status() == KakaoPaymentStatus.CANCEL_PAYMENT) {
                throw new KakaoException(KakaoErrorCode.APPROVAL_FAILURE);
            }
            if (cancelAmount <= 0 || cancelAmount > existing.cancelableAmount()) {
                throw new KakaoException(KakaoErrorCode.CANCEL_AMOUNT_EXCEEDED);
            }
            return existing.cancel(cancelAmount, OffsetDateTime.now(clock));
        });
    }

    public KakaoPayment findByTid(String tid) {
        return repository.findByTid(tid)
                .orElseThrow(() -> new KakaoException(KakaoErrorCode.NOT_FOUND_TID));
    }
}
