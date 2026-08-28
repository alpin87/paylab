package dev.paylab.mockpg.toss;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.paylab.mockpg.toss.repository.TossPaymentRepository;
import dev.paylab.mockpg.toss.security.TossSecretKeyFilter;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

// 결제창은 paymentKey 의 출처다 — 실제 흐름에서 가맹점은 이걸 지어내지 않고 결제창에서 받는다.
// 리다이렉트 파라미터 이름은 규격이므로 이름 단위로 증명한다 (toss/GUIDE.md).
@SpringBootTest
class TossCheckoutTest {

    static final String AUTH =
            "Basic " + Base64.getEncoder().encodeToString("sk_test_paylab:".getBytes(StandardCharsets.UTF_8));
    static final String SUCCESS_URL = "https://shop.example/success";
    static final String FAIL_URL = "https://shop.example/fail";

    MockMvc mvc;

    @Autowired
    WebApplicationContext context;

    @Autowired
    TossSecretKeyFilter secretKeyFilter;

    @Autowired
    TossPaymentRepository repository;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(secretKeyFilter).build();
        repository.clear();
    }

    private static Map<String, String> queryOf(String url) {
        Map<String, String> params = new HashMap<>();
        String query = URI.create(url).getRawQuery();
        if (query == null) {
            return params;
        }
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            params.put(pair.substring(0, eq),
                    java.net.URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
        }
        return params;
    }

    private String checkoutQuery(String orderId, long amount) {
        return "?orderId=" + orderId + "&amount=" + amount
                + "&successUrl=" + SUCCESS_URL + "&failUrl=" + FAIL_URL;
    }

    @Test
    void 결제창이_열리고_주문_정보가_보인다() throws Exception {
        mvc.perform(get("/mock/toss/checkout")
                        .param("orderId", "order_abc123")
                        .param("amount", "15000")
                        .param("orderName", "테스트 상품")
                        .param("successUrl", SUCCESS_URL)
                        .param("failUrl", FAIL_URL))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(Matchers.containsString("MOCK")))
                .andExpect(content().string(Matchers.containsString("테스트 상품")))
                .andExpect(content().string(Matchers.containsString("15,000")));
    }

    @Test
    void 결제하면_successUrl_로_orderId_paymentKey_amount_가_붙어_돌아간다() throws Exception {
        MvcResult result = mvc.perform(post("/mock/toss/checkout/success" + checkoutQuery("order_abc123", 15000)))
                .andExpect(status().isSeeOther())
                .andReturn();

        String location = result.getResponse().getHeader("Location");
        assertThat(location).startsWith(SUCCESS_URL);

        Map<String, String> params = queryOf(location);
        assertThat(params).containsOnlyKeys("orderId", "paymentKey", "amount");
        assertThat(params.get("orderId")).isEqualTo("order_abc123");
        assertThat(params.get("amount")).isEqualTo("15000");
        // 문서의 예시 paymentKey 는 영숫자 48자다
        assertThat(params.get("paymentKey")).matches("[A-Za-z0-9]{48}");
    }

    @Test
    void 결제창이_준_paymentKey_로_승인이_된다() throws Exception {
        MvcResult redirect = mvc.perform(post("/mock/toss/checkout/success" + checkoutQuery("order_abc123", 15000)))
                .andExpect(status().isSeeOther())
                .andReturn();
        Map<String, String> params = queryOf(redirect.getResponse().getHeader("Location"));

        // 가맹점 서버가 받은 값을 그대로 confirm 에 넘기는 것이 실제 흐름이다
        mvc.perform(post("/v1/payments/confirm")
                        .header("Authorization", AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentKey\":\"%s\",\"orderId\":\"%s\",\"amount\":%s}".formatted(
                                params.get("paymentKey"), params.get("orderId"), params.get("amount"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.totalAmount").value(15000));
    }

    @Test
    void 사용자_취소는_orderId_없이_PAY_PROCESS_CANCELED_로_돌아간다() throws Exception {
        MvcResult result = mvc.perform(post("/mock/toss/checkout/cancel" + checkoutQuery("order_abc123", 15000)))
                .andExpect(status().isSeeOther())
                .andReturn();

        Map<String, String> params = queryOf(result.getResponse().getHeader("Location"));
        assertThat(params.get("code")).isEqualTo("PAY_PROCESS_CANCELED");
        assertThat(params.get("message")).isEqualTo("사용자에 의해 결제가 취소되었습니다.");
        // 규격: 사용자 취소는 결제 과정 자체가 중단된 것이라 orderId 가 전달되지 않는다
        assertThat(params).doesNotContainKey("orderId");
    }

    @Test
    void 카드사_거절은_orderId_와_함께_REJECT_CARD_COMPANY_로_돌아간다() throws Exception {
        MvcResult result = mvc.perform(post("/mock/toss/checkout/reject" + checkoutQuery("order_abc123", 15000)))
                .andExpect(status().isSeeOther())
                .andReturn();

        Map<String, String> params = queryOf(result.getResponse().getHeader("Location"));
        assertThat(params.get("code")).isEqualTo("REJECT_CARD_COMPANY");
        assertThat(params.get("message")).isEqualTo("결제 승인이 거절되었습니다.");
        assertThat(params.get("orderId")).isEqualTo("order_abc123");
    }

    @Test
    void 규격을_벗어난_orderId_는_결제창이_거절한다() throws Exception {
        // 규격: 영문·숫자·-·_ 로 6~64자
        mvc.perform(get("/mock/toss/checkout")
                        .param("orderId", "짧음")
                        .param("amount", "15000")
                        .param("successUrl", SUCCESS_URL)
                        .param("failUrl", FAIL_URL))
                .andExpect(status().isBadRequest());

        mvc.perform(get("/mock/toss/checkout")
                        .param("orderId", "order_abc123")
                        .param("amount", "0")
                        .param("successUrl", SUCCESS_URL)
                        .param("failUrl", FAIL_URL))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 돌아갈_주소가_http_가_아니면_결제창이_거절한다() throws Exception {
        // 검증하지 않으면 리다이렉트 시점에 터져 원인을 알기 어려운 500 이 난다.
        // javascript: 같은 주소를 그대로 실어 보내지도 않는다.
        mvc.perform(get("/mock/toss/checkout")
                        .param("orderId", "order_abc123")
                        .param("amount", "15000")
                        .param("successUrl", "javascript:alert(1)")
                        .param("failUrl", FAIL_URL))
                .andExpect(status().isBadRequest());

        mvc.perform(get("/mock/toss/checkout")
                        .param("orderId", "order_abc123")
                        .param("amount", "15000")
                        .param("successUrl", "h t t p://안 되는 주소")
                        .param("failUrl", FAIL_URL))
                .andExpect(status().isBadRequest());

        // 리다이렉트 단계에서도 같은 검증이 걸린다 — 결제창을 거치지 않고 직접 호출할 수 있어서다
        mvc.perform(post("/mock/toss/checkout/success")
                        .param("orderId", "order_abc123")
                        .param("amount", "15000")
                        .param("successUrl", "javascript:alert(1)"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 결제창은_시크릿_키_없이_열린다() throws Exception {
        mvc.perform(get("/mock/toss/checkout")
                        .param("orderId", "order_abc123")
                        .param("amount", "15000")
                        .param("successUrl", SUCCESS_URL)
                        .param("failUrl", FAIL_URL))
                .andExpect(status().isOk());
    }
}
