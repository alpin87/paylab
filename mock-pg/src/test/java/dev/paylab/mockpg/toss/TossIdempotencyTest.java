package dev.paylab.mockpg.toss;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.paylab.mockpg.toss.controller.TossIdempotencyFilter;
import dev.paylab.mockpg.toss.repository.TossIdempotencyRepository;
import dev.paylab.mockpg.toss.repository.TossPaymentRepository;
import dev.paylab.mockpg.toss.security.TossSecretKeyFilter;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

// 멱등키 규격은 toss/GUIDE.md 참조. 재시도해도 이중 결제가 나지 않는다는 성질이 핵심이다 —
// A3 의 "타임아웃 후 성공(응답 유실)" 시나리오가 이것 위에서 안전해진다.
@SpringBootTest
class TossIdempotencyTest {

    static final String AUTH =
            "Basic " + Base64.getEncoder().encodeToString("sk_test_paylab:".getBytes(StandardCharsets.UTF_8));

    MockMvc mvc;

    @Autowired
    WebApplicationContext context;

    @Autowired
    TossSecretKeyFilter secretKeyFilter;

    @Autowired
    TossIdempotencyFilter idempotencyFilter;

    @Autowired
    TossPaymentRepository paymentRepository;

    @Autowired
    TossIdempotencyRepository idempotencyRepository;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(secretKeyFilter, idempotencyFilter)
                .build();
        paymentRepository.clear();
        idempotencyRepository.clear();
    }

    private ResultActions confirm(String paymentKey, String orderId, long amount, String idempotencyKey)
            throws Exception {
        var request = post("/v1/payments/confirm")
                .header("Authorization", AUTH)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentKey\":\"%s\",\"orderId\":\"%s\",\"amount\":%d}"
                        .formatted(paymentKey, orderId, amount));
        if (idempotencyKey != null) {
            request = request.header("Idempotency-Key", idempotencyKey);
        }
        return mvc.perform(request);
    }

    @Test
    void 같은_멱등키로_다시_보내면_최초_응답이_그대로_재생된다() throws Exception {
        MvcResult first = confirm("pay_idem", "order_idem", 10000, "key-1")
                .andExpect(status().isOk())
                .andReturn();

        MvcResult second = confirm("pay_idem", "order_idem", 10000, "key-1")
                .andExpect(status().isOk())
                .andReturn();

        // 두 번째는 실제 처리가 일어나지 않으므로 에러(ALREADY_PROCESSED_PAYMENT)가 아니라
        // 최초 응답과 완전히 같은 본문이 돌아온다 — transactionKey 까지 동일하다
        assertThat(second.getResponse().getContentAsString())
                .isEqualTo(first.getResponse().getContentAsString());
    }

    @Test
    void 멱등키가_없으면_재요청은_평소대로_거절된다() throws Exception {
        confirm("pay_noidem", "order_noidem", 10000, null).andExpect(status().isOk());
        confirm("pay_noidem", "order_noidem", 10000, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ALREADY_PROCESSED_PAYMENT"));
    }

    @Test
    void 멱등키가_다르면_별개_요청이다() throws Exception {
        confirm("pay_k1", "order_k1", 10000, "key-A").andExpect(status().isOk());
        // 같은 결제를 다른 멱등키로 보내면 재생 대상이 아니므로 실제 처리로 넘어가 거절된다
        confirm("pay_k1", "order_k1", 10000, "key-B")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ALREADY_PROCESSED_PAYMENT"));
    }

    @Test
    void 스코프가_다르면_같은_멱등키를_써도_충돌하지_않는다() throws Exception {
        // 규격상 스코프는 멱등키 + API 키 + 주소 + 메서드다. 주소가 다르면 별개다.
        confirm("pay_scope", "order_scope", 10000, "shared-key").andExpect(status().isOk());

        mvc.perform(post("/v1/payments/pay_scope/cancel")
                        .header("Authorization", AUTH)
                        .header("Idempotency-Key", "shared-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancelReason\":\"취소\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELED"));
    }

    @Test
    void 멱등키가_300자를_넘으면_INVALID_IDEMPOTENCY_KEY() throws Exception {
        confirm("pay_long", "order_long", 10000, "k".repeat(301))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_IDEMPOTENCY_KEY"))
                .andExpect(jsonPath("$.message").value("멱등키는 300자 이하여야 합니다."));

        // 300자 자체는 허용된다
        confirm("pay_300", "order_300", 10000, "k".repeat(300)).andExpect(status().isOk());
    }

    @Test
    void 조회에서는_멱등키_헤더가_무시된다() throws Exception {
        confirm("pay_get", "order_get", 10000, "key-get").andExpect(status().isOk());

        // 규격: GET 요청의 멱등키 헤더는 에러가 아니라 무시된다. 길이가 넘어도 마찬가지다.
        mvc.perform(get("/v1/payments/pay_get")
                        .header("Authorization", AUTH)
                        .header("Idempotency-Key", "k".repeat(400)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentKey").value("pay_get"));
    }
}
