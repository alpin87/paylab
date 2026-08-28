package dev.paylab.mockpg.toss;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
class TossPaymentApiTest {

    static final String AUTH =
            "Basic " + Base64.getEncoder().encodeToString("sk_test_paylab:".getBytes(StandardCharsets.UTF_8));

    MockMvc mvc;

    @Autowired
    WebApplicationContext context;

    @Autowired
    TossSecretKeyFilter secretKeyFilter;

    @Autowired
    TossPaymentRepository repository;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(secretKeyFilter)
                .build();
        repository.clear();
    }

    private org.springframework.test.web.servlet.ResultActions confirm(String paymentKey, String orderId, long amount)
            throws Exception {
        return mvc.perform(post("/v1/payments/confirm")
                .header("Authorization", AUTH)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"paymentKey\":\"%s\",\"orderId\":\"%s\",\"amount\":%d}"
                        .formatted(paymentKey, orderId, amount)));
    }

    @Test
    void 승인하면_DONE_상태와_잔액이_규격_필드로_내려온다() throws Exception {
        confirm("pay_1", "order_1", 10000)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentKey").value("pay_1"))
                .andExpect(jsonPath("$.orderId").value("order_1"))
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.totalAmount").value(10000))
                .andExpect(jsonPath("$.balanceAmount").value(10000))
                .andExpect(jsonPath("$.currency").value("KRW"))
                .andExpect(jsonPath("$.approvedAt").exists())
                .andExpect(jsonPath("$.lastTransactionKey").exists());
    }

    @Test
    void 같은_paymentKey_재승인은_ALREADY_PROCESSED_PAYMENT() throws Exception {
        confirm("pay_dup", "order_a", 10000).andExpect(status().isOk());
        confirm("pay_dup", "order_a", 10000)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ALREADY_PROCESSED_PAYMENT"));
    }

    @Test
    void 시크릿_키가_없거나_형식이_다르면_UNAUTHORIZED_KEY() throws Exception {
        mvc.perform(post("/v1/payments/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED_KEY"));

        String liveKey = "Basic " + Base64.getEncoder()
                .encodeToString("sk_live_paylab:".getBytes(StandardCharsets.UTF_8));
        mvc.perform(get("/v1/payments/pay_1").header("Authorization", liveKey))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 없는_결제_조회는_NOT_FOUND_PAYMENT() throws Exception {
        mvc.perform(get("/v1/payments/none").header("Authorization", AUTH))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND_PAYMENT"));
    }

    @Test
    void 부분취소가_누적되고_잔액이_0이_되면_CANCELED가_된다() throws Exception {
        confirm("pay_c", "order_c", 10000).andExpect(status().isOk());

        mvc.perform(post("/v1/payments/pay_c/cancel")
                        .header("Authorization", AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancelReason\":\"부분 취소\",\"cancelAmount\":3000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PARTIAL_CANCELED"))
                .andExpect(jsonPath("$.balanceAmount").value(7000));

        mvc.perform(post("/v1/payments/pay_c/cancel")
                        .header("Authorization", AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancelReason\":\"잔액 전체 취소\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELED"))
                .andExpect(jsonPath("$.balanceAmount").value(0))
                .andExpect(jsonPath("$.cancels", hasSize(2)));
    }

    @Test
    void 이미_취소된_결제의_재취소는_NOT_CANCELABLE_PAYMENT() throws Exception {
        // 금액 문제가 아니라 결제 상태의 문제라 코드가 다르다.
        // 토스 문서가 상충하는 지점이라 근거는 toss/GUIDE.md 에 기록돼 있다.
        confirm("pay_rc", "order_rc", 5000).andExpect(status().isOk());
        mvc.perform(post("/v1/payments/pay_rc/cancel")
                        .header("Authorization", AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancelReason\":\"전액 취소\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELED"));

        mvc.perform(post("/v1/payments/pay_rc/cancel")
                        .header("Authorization", AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancelReason\":\"또 취소\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_CANCELABLE_PAYMENT"))
                .andExpect(jsonPath("$.message").value("취소 할 수 없는 결제 입니다."));
    }

    @Test
    void 잔액을_넘는_취소는_NOT_CANCELABLE_AMOUNT() throws Exception {
        confirm("pay_o", "order_o", 5000).andExpect(status().isOk());
        mvc.perform(post("/v1/payments/pay_o/cancel")
                        .header("Authorization", AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancelReason\":\"초과\",\"cancelAmount\":6000}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_CANCELABLE_AMOUNT"));
    }

    @Test
    void orderId로도_조회된다() throws Exception {
        confirm("pay_q", "order_q", 1000).andExpect(status().isOk());
        mvc.perform(get("/v1/payments/orders/order_q").header("Authorization", AUTH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentKey").value("pay_q"));
    }
}
