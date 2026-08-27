package dev.paylab.mockpg.kakao.controller;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.paylab.mockpg.kakao.domain.KakaoPayment;
import dev.paylab.mockpg.kakao.dto.ApproveRequest;
import dev.paylab.mockpg.kakao.dto.CancelRequest;
import dev.paylab.mockpg.kakao.dto.ReadyRequest;
import dev.paylab.mockpg.kakao.error.KakaoErrorCode;
import dev.paylab.mockpg.kakao.error.KakaoException;
import dev.paylab.mockpg.kakao.service.KakaoPaymentService;
import java.time.OffsetDateTime;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

// 경로는 실제 카카오페이 open-api 와 동일하게 유지한다 (/online/v1/payment/*).
// 조회까지 POST 인 것도 카카오페이 방식 그대로다.
@RestController
public class KakaoPaymentController {

    public record ReadyResponse(
            String tid,
            @JsonProperty("next_redirect_pc_url") String nextRedirectPcUrl,
            @JsonProperty("next_redirect_mobile_url") String nextRedirectMobileUrl,
            @JsonProperty("created_at") OffsetDateTime createdAt
    ) {
    }

    public record OrderRequest(String cid, String tid) {
    }

    private final KakaoPaymentService service;

    public KakaoPaymentController(KakaoPaymentService service) {
        this.service = service;
    }

    @PostMapping("/online/v1/payment/ready")
    public ReadyResponse ready(@RequestBody ReadyRequest request) {
        if (request.cid() == null || request.partnerOrderId() == null || request.partnerUserId() == null
                || request.totalAmount() == null || request.totalAmount() <= 0) {
            throw new KakaoException(KakaoErrorCode.INVALID_REQUEST);
        }
        KakaoPayment payment = service.ready(request.cid(), request.partnerOrderId(),
                request.partnerUserId(), request.itemName(), request.totalAmount());
        return new ReadyResponse(
                payment.tid(),
                "https://mock-pg.local/kakao/redirect/pc/" + payment.tid(),
                "https://mock-pg.local/kakao/redirect/mobile/" + payment.tid(),
                payment.createdAt());
    }

    @PostMapping("/online/v1/payment/approve")
    public KakaoPayment approve(@RequestBody ApproveRequest request) {
        if (request.tid() == null) {
            throw new KakaoException(KakaoErrorCode.INVALID_REQUEST);
        }
        return service.approve(request.tid(), request.partnerOrderId(),
                request.partnerUserId(), request.pgToken());
    }

    @PostMapping("/online/v1/payment/cancel")
    public KakaoPayment cancel(@RequestBody CancelRequest request) {
        if (request.tid() == null || request.cancelAmount() == null) {
            throw new KakaoException(KakaoErrorCode.INVALID_REQUEST);
        }
        return service.cancel(request.tid(), request.cancelAmount());
    }

    @PostMapping("/online/v1/payment/order")
    public KakaoPayment order(@RequestBody OrderRequest request) {
        if (request.tid() == null) {
            throw new KakaoException(KakaoErrorCode.INVALID_REQUEST);
        }
        return service.findByTid(request.tid());
    }
}
