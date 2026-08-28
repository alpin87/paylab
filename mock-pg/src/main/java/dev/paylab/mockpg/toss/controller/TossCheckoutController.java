package dev.paylab.mockpg.toss.controller;

import dev.paylab.mockpg.common.controller.CheckoutPage;
import dev.paylab.mockpg.common.controller.ReturnUrl;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// 목 결제창. 실제 흐름에서 paymentKey 는 결제창이 발급하는데, 결제창이 없으면
// 가맹점이 지어내야 한다 — 그 공백을 메운다.
//
// 재현 대상은 **결제창(구버전) 규격**이다: successUrl 에 orderId·paymentKey·amount 세 개만 붙는다.
// 주문서형·결제창형(구 결제위젯)은 paymentType 이 하나 더 붙지만, 목의 confirm 이 그 값을
// 쓰지 않으므로 더 단순한 쪽을 골랐다 (toss/GUIDE.md).
//
// 인증 필터 대상이 아니다(/v1/ 이 아니라 /mock/): 결제창은 사용자 브라우저가 여는 화면이라
// 상점 시크릿 키를 들고 있지 않다.
@RestController
public class TossCheckoutController {

    // charset 을 빼면 응답이 ISO-8859-1 로 나가 한글이 깨진다
    private static final MediaType HTML_UTF8 =
            new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8);
    private static final String KEY_ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    // 문서의 예시 paymentKey 는 둘 다 영숫자 48자다. 규격상 상한은 200자.
    private static final int KEY_LENGTH = 48;
    private static final String ORDER_ID_PATTERN = "^[A-Za-z0-9_-]{6,64}$";

    private final SecureRandom random = new SecureRandom();

    @GetMapping(value = "/mock/toss/checkout", produces = "text/html;charset=UTF-8")
    public ResponseEntity<String> page(@RequestParam String orderId,
                                       @RequestParam long amount,
                                       @RequestParam(defaultValue = "mock-pg order") String orderName,
                                       @RequestParam String successUrl,
                                       @RequestParam String failUrl) {
        if (!orderId.matches(ORDER_ID_PATTERN) || amount <= 0
                || !ReturnUrl.isValid(successUrl) || !ReturnUrl.isValid(failUrl)) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .contentType(HTML_UTF8)
                    .body("<!doctype html><meta charset=\"utf-8\"><p>[MOCK] orderId 는 6~64자"
                            + "(영문·숫자·-·_), amount 는 0보다 커야 하고,"
                            + " successUrl·failUrl 은 http(s) 주소여야 합니다.</p>");
        }
        String query = "?orderId=" + encode(orderId) + "&amount=" + amount
                + "&successUrl=" + encode(successUrl) + "&failUrl=" + encode(failUrl);
        return ResponseEntity.ok()
                .contentType(HTML_UTF8)
                .body(CheckoutPage.render("토스페이먼츠", orderName, amount, orderId,
                        List.of(new CheckoutPage.Action("결제하기", "/mock/toss/checkout/success" + query, true),
                                new CheckoutPage.Action("결제 취소", "/mock/toss/checkout/cancel" + query, false),
                                new CheckoutPage.Action("카드사 승인 거절", "/mock/toss/checkout/reject" + query, false))));
    }

    @PostMapping("/mock/toss/checkout/success")
    public ResponseEntity<Void> success(@RequestParam String orderId,
                                        @RequestParam long amount,
                                        @RequestParam String successUrl) {
        if (!ReturnUrl.isValid(successUrl)) {
            return ResponseEntity.badRequest().build();
        }
        String url = successUrl + separator(successUrl)
                + "orderId=" + encode(orderId)
                + "&paymentKey=" + newPaymentKey()
                + "&amount=" + amount;
        return seeOther(url);
    }

    // 사용자 취소일 때는 결제 과정 자체가 중단된 것이라 orderId 가 전달되지 않는다 (규격 확인)
    @PostMapping("/mock/toss/checkout/cancel")
    public ResponseEntity<Void> cancel(@RequestParam String failUrl) {
        if (!ReturnUrl.isValid(failUrl)) {
            return ResponseEntity.badRequest().build();
        }
        return seeOther(failUrl + separator(failUrl)
                + "code=PAY_PROCESS_CANCELED"
                + "&message=" + encode("사용자에 의해 결제가 취소되었습니다."));
    }

    @PostMapping("/mock/toss/checkout/reject")
    public ResponseEntity<Void> reject(@RequestParam String orderId, @RequestParam String failUrl) {
        if (!ReturnUrl.isValid(failUrl)) {
            return ResponseEntity.badRequest().build();
        }
        return seeOther(failUrl + separator(failUrl)
                + "code=REJECT_CARD_COMPANY"
                + "&message=" + encode("결제 승인이 거절되었습니다.")
                + "&orderId=" + encode(orderId));
    }

    private ResponseEntity<Void> seeOther(String url) {
        return ResponseEntity.status(HttpStatus.SEE_OTHER).location(URI.create(url)).build();
    }

    private String newPaymentKey() {
        StringBuilder key = new StringBuilder(KEY_LENGTH);
        for (int i = 0; i < KEY_LENGTH; i++) {
            key.append(KEY_ALPHABET.charAt(random.nextInt(KEY_ALPHABET.length())));
        }
        return key.toString();
    }

    private static String separator(String url) {
        return url.contains("?") ? "&" : "?";
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
