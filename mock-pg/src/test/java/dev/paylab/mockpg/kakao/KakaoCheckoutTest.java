package dev.paylab.mockpg.kakao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import tools.jackson.databind.ObjectMapper;

// 결제창이 메우는 것은 프로토콜 공백이다 — pg_token 은 원래 결제창이 발급한다.
// ready 응답의 next_redirect_* 가 실제로 열리는 주소인지, 그 화면이 approval_url 로
// pg_token 을 붙여 돌려보내는지가 증명 대상이다.
@SpringBootTest
class KakaoCheckoutTest {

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

    private String ready() throws Exception {
        MvcResult result = mvc.perform(post("/online/v1/payment/ready")
                        .header("Authorization", AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cid":"TC0ONETIME","partner_order_id":"order_1","partner_user_id":"user_1",
                                 "item_name":"초코파이","quantity":1,"total_amount":2200,"tax_free_amount":0,
                                 "approval_url":"https://shop.example/ok","cancel_url":"https://shop.example/cancel",
                                 "fail_url":"https://shop.example/fail"}"""))
                .andExpect(status().isOk())
                .andReturn();
        return mapper.readTree(result.getResponse().getContentAsString()).get("tid").asText();
    }

    @Test
    void ready_가_알려준_결제창_주소가_실제로_열린다() throws Exception {
        MvcResult result = mvc.perform(post("/online/v1/payment/ready")
                        .header("Authorization", AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cid":"TC0ONETIME","partner_order_id":"order_1","partner_user_id":"user_1",
                                 "item_name":"초코파이","quantity":1,"total_amount":2200,"tax_free_amount":0,
                                 "approval_url":"https://shop.example/ok","cancel_url":"https://shop.example/c",
                                 "fail_url":"https://shop.example/f"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.next_redirect_pc_url").exists())
                .andReturn();

        String pcUrl = mapper.readTree(result.getResponse().getContentAsString())
                .get("next_redirect_pc_url").asString();
        // 실물은 외부 도메인을 가리키지만 목은 자기 결제창을 가리켜야 흐름이 이어진다
        assertThat(pcUrl).contains("/mock/kakao/checkout/");

        String path = pcUrl.substring(pcUrl.indexOf("/mock/"));
        mvc.perform(get(path))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                // 실물을 베끼지 않고 목임을 밝힌다
                .andExpect(content().string(org.hamcrest.Matchers.containsString("MOCK")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("초코파이")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("2,200")));
    }

    @Test
    void 결제하기를_누르면_pg_token_을_붙여_approval_url_로_돌려보낸다() throws Exception {
        String tid = ready();

        MvcResult redirect = mvc.perform(post("/mock/kakao/checkout/" + tid + "/approve"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string("Location", org.hamcrest.Matchers.startsWith("https://shop.example/ok")))
                .andReturn();

        String location = redirect.getResponse().getHeader("Location");
        assertThat(location).contains("pg_token=");

        // 받은 pg_token 으로 가맹점 서버가 승인을 호출하는 것이 실제 흐름이다
        String pgToken = location.substring(location.indexOf("pg_token=") + "pg_token=".length());
        mvc.perform(post("/online/v1/payment/approve")
                        .header("Authorization", AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cid":"TC0ONETIME","tid":"%s","partner_order_id":"order_1",
                                 "partner_user_id":"user_1","pg_token":"%s"}""".formatted(tid, pgToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount.total").value(2200));
    }

    @Test
    void 결제_취소를_누르면_cancel_url_로_돌아간다() throws Exception {
        String tid = ready();
        mvc.perform(post("/mock/kakao/checkout/" + tid + "/cancel"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string("Location", "https://shop.example/cancel"));
    }

    @Test
    void 없는_결제의_결제창은_404() throws Exception {
        mvc.perform(get("/mock/kakao/checkout/T_none")).andExpect(status().isNotFound());
        mvc.perform(post("/mock/kakao/checkout/T_none/approve")).andExpect(status().isNotFound());
    }

    @Test
    void 결제창은_시크릿_키_없이_열린다() throws Exception {
        // 결제창은 사용자 브라우저가 여는 화면이라 상점 시크릿 키를 들고 있지 않다
        String tid = ready();
        mvc.perform(get("/mock/kakao/checkout/" + tid)).andExpect(status().isOk());
    }

    @Test
    void 주문명에_HTML_이_섞여도_화면이_깨지지_않는다() throws Exception {
        MvcResult result = mvc.perform(post("/online/v1/payment/ready")
                        .header("Authorization", AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cid":"TC0ONETIME","partner_order_id":"o<script>","partner_user_id":"user_1",
                                 "item_name":"<img src=x onerror=alert(1)>","quantity":1,
                                 "total_amount":2200,"tax_free_amount":0,
                                 "approval_url":"https://shop.example/ok","cancel_url":"https://shop.example/c",
                                 "fail_url":"https://shop.example/f"}"""))
                .andExpect(status().isOk())
                .andReturn();
        String tid = mapper.readTree(result.getResponse().getContentAsString()).get("tid").asString();

        mvc.perform(get("/mock/kakao/checkout/" + tid))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("<img src=x"))))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("&lt;img")));
    }
}
