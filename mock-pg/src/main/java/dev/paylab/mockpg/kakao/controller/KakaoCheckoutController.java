package dev.paylab.mockpg.kakao.controller;

import dev.paylab.mockpg.common.controller.CheckoutPage;
import dev.paylab.mockpg.kakao.domain.KakaoPayment;
import dev.paylab.mockpg.kakao.domain.RedirectUrls;
import dev.paylab.mockpg.kakao.repository.KakaoPaymentRepository;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.net.URLEncoder;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

// 목 결제창. 실제 흐름에서 pg_token 은 사용자가 결제창에서 인증을 마쳐야 발급되는데,
// 결제창이 없으면 가맹점이 pg_token 을 지어내야 한다 — 그 공백을 메운다.
// 인증 필터 대상이 아니다(/online/ 이 아니라 /mock/): 결제창은 사용자 브라우저가 여는 화면이라
// 상점 시크릿 키를 들고 있지 않다. 실제 카카오 결제창도 마찬가지다.
@RestController
public class KakaoCheckoutController {

    // charset 을 빼면 응답이 ISO-8859-1 로 나가 한글이 깨진다
    private static final MediaType HTML_UTF8 =
            new MediaType(MediaType.TEXT_HTML, java.nio.charset.StandardCharsets.UTF_8);

    private final KakaoPaymentRepository repository;

    public KakaoCheckoutController(KakaoPaymentRepository repository) {
        this.repository = repository;
    }

    @GetMapping(value = "/mock/kakao/checkout/{tid}", produces = "text/html;charset=UTF-8")
    public ResponseEntity<String> page(@PathVariable String tid) {
        KakaoPayment payment = repository.findByTid(tid).orElse(null);
        if (payment == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .contentType(HTML_UTF8)
                    .body("<!doctype html><meta charset=\"utf-8\"><p>[MOCK] 없는 결제 요청입니다.</p>");
        }
        String base = "/mock/kakao/checkout/" + tid;
        return ResponseEntity.ok()
                .contentType(HTML_UTF8)
                .body(CheckoutPage.render("카카오페이", payment.itemName(), payment.totalAmount(),
                        payment.partnerOrderId(),
                        List.of(new CheckoutPage.Action("결제하기", base + "/approve", true),
                                new CheckoutPage.Action("결제 취소", base + "/cancel", false))));
    }

    // 사용자가 인증을 마친 것으로 보고 pg_token 을 발급해 가맹점 approval_url 로 돌려보낸다.
    // 승인(approve) API 호출은 가맹점 서버의 몫이다 — 실제 흐름 그대로다.
    @PostMapping("/mock/kakao/checkout/{tid}/approve")
    public ResponseEntity<Void> approve(@PathVariable String tid) {
        return redirect(tid, urls -> urls.approvalUrl(),
                "pg_token=" + UUID.randomUUID().toString().replace("-", ""));
    }

    @PostMapping("/mock/kakao/checkout/{tid}/cancel")
    public ResponseEntity<Void> cancel(@PathVariable String tid) {
        return redirect(tid, urls -> urls.cancelUrl(), null);
    }

    private ResponseEntity<Void> redirect(String tid,
                                          java.util.function.Function<RedirectUrls, String> pick,
                                          String extraQuery) {
        KakaoPayment payment = repository.findByTid(tid).orElse(null);
        if (payment == null || payment.redirectUrls() == null) {
            return ResponseEntity.notFound().build();
        }
        String target = pick.apply(payment.redirectUrls());
        if (target == null || target.isBlank()) {
            return ResponseEntity.notFound().build();
        }
        String separator = target.contains("?") ? "&" : "?";
        String url = extraQuery == null ? target : target + separator + extraQuery;
        return ResponseEntity.status(HttpStatus.SEE_OTHER).location(URI.create(url)).build();
    }

    static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
