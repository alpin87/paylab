package dev.paylab.mockpg.kakao.controller;

import dev.paylab.mockpg.common.config.PublicBaseUrl;
import dev.paylab.mockpg.common.controller.ReturnUrl;
import dev.paylab.mockpg.kakao.domain.KakaoPayment;
import dev.paylab.mockpg.kakao.domain.RedirectUrls;
import dev.paylab.mockpg.kakao.dto.Amount;
import dev.paylab.mockpg.kakao.dto.ApproveRequest;
import dev.paylab.mockpg.kakao.dto.ApproveResponse;
import dev.paylab.mockpg.kakao.dto.CancelRequest;
import dev.paylab.mockpg.kakao.dto.CancelResponse;
import dev.paylab.mockpg.kakao.dto.OrderRequest;
import dev.paylab.mockpg.kakao.dto.OrderResponse;
import dev.paylab.mockpg.kakao.dto.ReadyRequest;
import dev.paylab.mockpg.kakao.dto.ReadyResponse;
import dev.paylab.mockpg.kakao.error.KakaoErrorCode;
import dev.paylab.mockpg.kakao.error.KakaoException;
import dev.paylab.mockpg.kakao.service.KakaoPaymentService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

// 경로는 실제 카카오페이 open-api 와 동일하게 유지한다 (/online/v1/payment/*).
// 조회까지 POST 인 것도 카카오페이 방식 그대로다.
// 응답은 도메인이 아니라 dto 를 내보낸다 — 카카오 규격은 snake_case 에 금액이 객체라
// 도메인을 그대로 직렬화하면 규격이 깨진다 (kakao/GUIDE.md).
@RestController
public class KakaoPaymentController {

    private static final String DEFAULT_METHOD = "MONEY";

    private final KakaoPaymentService service;
    private final PublicBaseUrl baseUrl;

    public KakaoPaymentController(KakaoPaymentService service, PublicBaseUrl baseUrl) {
        this.service = service;
        this.baseUrl = baseUrl;
    }

    @PostMapping("/online/v1/payment/ready")
    public ReadyResponse ready(@RequestBody ReadyRequest request) {
        if (isBlank(request.cid()) || isBlank(request.partnerOrderId()) || isBlank(request.partnerUserId())
                || isBlank(request.itemName())
                || request.quantity() == null || request.quantity() <= 0
                || request.totalAmount() == null || request.totalAmount() <= 0
                || request.taxFreeAmount() == null || request.taxFreeAmount() < 0
                || request.taxFreeAmount() > request.totalAmount()
                // 부가세도 총액 안에 들어와야 한다. 검증하지 않으면 음수·과대값이 저장되고,
                // 취소가 잔여 부가세를 기준으로 계산하므로 그 오염이 취소 응답까지 번진다.
                || (request.vatAmount() != null
                        && (request.vatAmount() < 0 || request.vatAmount() > request.totalAmount()))
                // 규격상 필수 — 없으면 결제창이 사용자를 어디로 돌려보낼지 알 수 없다
                || !ReturnUrl.isValid(request.approvalUrl())
                || !ReturnUrl.isValid(request.cancelUrl())
                || !ReturnUrl.isValid(request.failUrl())) {
            throw new KakaoException(KakaoErrorCode.INVALID_REQUEST);
        }
        String method = request.paymentMethodType() == null ? DEFAULT_METHOD : request.paymentMethodType();
        if (!"MONEY".equals(method) && !"CARD".equals(method)) {
            throw new KakaoException(KakaoErrorCode.INVALID_REQUEST);
        }
        return ReadyResponse.from(service.ready(request.cid(), request.partnerOrderId(),
                request.partnerUserId(), request.itemName(), request.quantity(), request.totalAmount(),
                request.taxFreeAmount(), request.vatAmount(), method,
                new RedirectUrls(request.approvalUrl(), request.cancelUrl(), request.failUrl())), baseUrl);
    }

    @PostMapping("/online/v1/payment/approve")
    public ApproveResponse approve(@RequestBody ApproveRequest request) {
        if (isBlank(request.cid()) || isBlank(request.tid())
                || isBlank(request.partnerOrderId()) || isBlank(request.partnerUserId())) {
            throw new KakaoException(KakaoErrorCode.INVALID_REQUEST);
        }
        return ApproveResponse.from(service.approve(request.cid(), request.tid(), request.partnerOrderId(),
                request.partnerUserId(), request.pgToken(), request.totalAmount()));
    }

    @PostMapping("/online/v1/payment/cancel")
    public CancelResponse cancel(@RequestBody CancelRequest request) {
        // cancel_tax_free_amount 는 규격상 필수다. 선택으로 두면 취소 내역이 원 결제의
        // 과세·비과세 구성과 어긋나 잔여 금액이 모순된 값이 된다.
        if (isBlank(request.cid()) || isBlank(request.tid())
                || request.cancelAmount() == null
                || request.cancelTaxFreeAmount() == null
                || request.cancelTaxFreeAmount() < 0
                || request.cancelTaxFreeAmount() > request.cancelAmount()) {
            throw new KakaoException(KakaoErrorCode.INVALID_REQUEST);
        }
        KakaoPayment payment = service.cancel(request.cid(), request.tid(), request.cancelAmount(),
                request.cancelTaxFreeAmount(), request.cancelVatAmount());
        // 이번 취소분은 방금 쌓인 마지막 취소 내역 그대로다 — 부가세를 여기서 다시 계산하면
        // 잔여 한도에 맞춰 조정된 값과 갈린다
        return CancelResponse.from(payment);
    }

    @PostMapping("/online/v1/payment/order")
    public OrderResponse order(@RequestBody OrderRequest request) {
        if (isBlank(request.cid()) || isBlank(request.tid())) {
            throw new KakaoException(KakaoErrorCode.INVALID_REQUEST);
        }
        return OrderResponse.from(service.findByTid(request.cid(), request.tid()));
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
