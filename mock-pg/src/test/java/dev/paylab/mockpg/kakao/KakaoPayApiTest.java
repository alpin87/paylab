package dev.paylab.mockpg.kakao;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import tools.jackson.databind.ObjectMapper;
import dev.paylab.mockpg.kakao.repository.KakaoPaymentRepository;
import dev.paylab.mockpg.kakao.security.KakaoSecretKeyFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
class KakaoPayApiTest {

    static final String AUTH = "SECRET_KEY DEV_paylab_mock_key";

    MockMvc mvc;

    @Autowired
    WebApplicationContext context;

    @Autowired
    KakaoSecretKeyFilter filter;

    @Autowired
    KakaoPaymentRepository repository;

    final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(filter).build();
        repository.clear();
    }

    private String ready(long amount) throws Exception {
        MvcResult result = mvc.perform(post("/online/v1/payment/ready")
                        .header("Authorization", AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cid":"TC0ONETIME","partner_order_id":"order_1","partner_user_id":"user_1",
                                 "item_name":"테스트 상품","total_amount":%d}""".formatted(amount)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tid").exists())
                .andExpect(jsonPath("$.next_redirect_pc_url").exists())
                .andReturn();
        return mapper.readTree(result.getResponse().getContentAsString()).get("tid").asText();
    }

    private org.springframework.test.web.servlet.ResultActions approve(String tid, String pgToken) throws Exception {
        return mvc.perform(post("/online/v1/payment/approve")
                .header("Authorization", AUTH)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"cid":"TC0ONETIME","tid":"%s","partner_order_id":"order_1",
                         "partner_user_id":"user_1","pg_token":"%s"}""".formatted(tid, pgToken)));
    }

    @Test
    void ready_후_approve_하면_SUCCESS_PAYMENT() throws Exception {
        String tid = ready(20000);
        approve(tid, "pg_token_ok")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS_PAYMENT"))
                .andExpect(jsonPath("$.totalAmount").value(20000))
                .andExpect(jsonPath("$.approvedAt").exists());
    }

    @Test
    void 같은_tid_재승인은_APPROVAL_FAILURE() throws Exception {
        String tid = ready(20000);
        approve(tid, "pg_token_ok").andExpect(status().isOk());
        approve(tid, "pg_token_ok")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value(-780));
    }

    @Test
    void 없는_tid_승인은_NOT_FOUND() throws Exception {
        approve("T_none", "pg_token_ok")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value(-781));
    }

    @Test
    void 부분취소_누적_후_전액이_되면_CANCEL_PAYMENT() throws Exception {
        String tid = ready(10000);
        approve(tid, "pg_token_ok").andExpect(status().isOk());

        mvc.perform(post("/online/v1/payment/cancel")
                        .header("Authorization", AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cid\":\"TC0ONETIME\",\"tid\":\"%s\",\"cancel_amount\":4000}".formatted(tid)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PART_CANCEL_PAYMENT"));

        mvc.perform(post("/online/v1/payment/cancel")
                        .header("Authorization", AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cid\":\"TC0ONETIME\",\"tid\":\"%s\",\"cancel_amount\":6000}".formatted(tid)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCEL_PAYMENT"))
                .andExpect(jsonPath("$.canceledAmount").value(10000));
    }

    @Test
    void 시크릿_키_형식이_다르면_거절된다() throws Exception {
        mvc.perform(post("/online/v1/payment/ready")
                        .header("Authorization", "SECRET_KEY PRD_real_key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error_code").value(-401));
    }
}
