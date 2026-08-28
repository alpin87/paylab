package dev.paylab.mockpg.kakao;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.paylab.mockpg.kakao.repository.KakaoPaymentRepository;
import dev.paylab.mockpg.kakao.security.KakaoSecretKeyFilter;
import org.hamcrest.Matchers;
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
import tools.jackson.databind.ObjectMapper;

// 응답 필드명·구조는 카카오페이 공식 문서 기준 (kakao/GUIDE.md).
// 규격이 snake_case 라서 필드명 자체가 증명 대상이다 — 실 클라이언트를 붙이면 여기서 깨진다.
@SpringBootTest
class KakaoPayApiTest {

    static final String AUTH = "SECRET_KEY DEV_paylab_mock_key";
    static final String DATE_FORMAT = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}";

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

    private ResultActions readyRequest(String body) throws Exception {
        return mvc.perform(post("/online/v1/payment/ready")
                .header("Authorization", AUTH)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private String ready(long amount, long taxFree, String method) throws Exception {
        MvcResult result = readyRequest("""
                {"cid":"TC0ONETIME","partner_order_id":"order_1","partner_user_id":"user_1",
                 "item_name":"초코파이","quantity":1,"total_amount":%d,"tax_free_amount":%d,
                 "payment_method_type":"%s",
                 "approval_url":"https://shop.example/ok","cancel_url":"https://shop.example/cancel",
                 "fail_url":"https://shop.example/fail"}""".formatted(amount, taxFree, method))
                .andExpect(status().isOk())
                .andReturn();
        return mapper.readTree(result.getResponse().getContentAsString()).get("tid").asText();
    }

    private String readyMoney(long amount) throws Exception {
        return ready(amount, 0, "MONEY");
    }

    private ResultActions approve(String tid, String orderId) throws Exception {
        return mvc.perform(post("/online/v1/payment/approve")
                .header("Authorization", AUTH)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"cid":"TC0ONETIME","tid":"%s","partner_order_id":"%s",
                         "partner_user_id":"user_1","pg_token":"mock_pg_token"}""".formatted(tid, orderId)));
    }

    private ResultActions cancel(String tid, String body) throws Exception {
        return mvc.perform(post("/online/v1/payment/cancel")
                .header("Authorization", AUTH)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body.formatted(tid)));
    }

    private ResultActions order(String tid) throws Exception {
        return mvc.perform(post("/online/v1/payment/order")
                .header("Authorization", AUTH)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"cid\":\"TC0ONETIME\",\"tid\":\"%s\"}".formatted(tid)));
    }

    @Test
    void ready_응답은_규격의_다섯_필드뿐이고_aid_sid_status_가_없다() throws Exception {
        MvcResult result = readyRequest("""
                {"cid":"TC0ONETIME","partner_order_id":"order_1","partner_user_id":"user_1",
                 "item_name":"초코파이","quantity":1,"total_amount":2200,"tax_free_amount":0,
                 "approval_url":"https://shop.example/ok","cancel_url":"https://shop.example/c",
                 "fail_url":"https://shop.example/f"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created_at").value(Matchers.matchesRegex(DATE_FORMAT)))
                .andReturn();

        // 금지 필드만 확인하면 6번째 필드가 늘어나도 통과한다 — 키 집합 자체를 단언한다
        var keys = new java.util.ArrayList<String>();
        mapper.readTree(result.getResponse().getContentAsString()).propertyNames().forEach(keys::add);
        org.assertj.core.api.Assertions.assertThat(keys).containsExactlyInAnyOrder(
                "tid", "next_redirect_app_url", "next_redirect_mobile_url",
                "next_redirect_pc_url", "created_at");
    }

    @Test
    void approve_응답은_snake_case_에_금액이_객체이고_status_가_없다() throws Exception {
        String tid = readyMoney(2200);
        approve(tid, "order_1")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aid").exists())
                .andExpect(jsonPath("$.tid").value(tid))
                .andExpect(jsonPath("$.cid").value("TC0ONETIME"))
                .andExpect(jsonPath("$.partner_order_id").value("order_1"))
                .andExpect(jsonPath("$.partner_user_id").value("user_1"))
                .andExpect(jsonPath("$.payment_method_type").value("MONEY"))
                .andExpect(jsonPath("$.item_name").value("초코파이"))
                .andExpect(jsonPath("$.quantity").value(1))
                .andExpect(jsonPath("$.amount.total").value(2200))
                .andExpect(jsonPath("$.amount.tax_free").value(0))
                .andExpect(jsonPath("$.amount.vat").value(200))
                .andExpect(jsonPath("$.amount.point").value(0))
                .andExpect(jsonPath("$.amount.discount").value(0))
                .andExpect(jsonPath("$.amount.green_deposit").value(0))
                .andExpect(jsonPath("$.created_at").value(Matchers.matchesRegex(DATE_FORMAT)))
                .andExpect(jsonPath("$.approved_at").value(Matchers.matchesRegex(DATE_FORMAT)))
                // 규격상 승인 응답에는 status 가 없다 — cancel·order 에만 있다
                .andExpect(jsonPath("$.status").doesNotExist())
                // 도메인 표기가 새어 나가면 안 된다
                .andExpect(jsonPath("$.totalAmount").doesNotExist())
                .andExpect(jsonPath("$.partnerOrderId").doesNotExist());
    }

    @Test
    void vat_는_미전송시_총액에서_비과세를_뺀_값의_11분의_1로_반올림된다() throws Exception {
        // (10000 - 1000) / 11 = 818.18... → 818
        String tid = ready(10000, 1000, "MONEY");
        approve(tid, "order_1")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount.vat").value(818))
                .andExpect(jsonPath("$.amount.tax_free").value(1000));
    }

    @Test
    void card_결제는_card_info_가_붙고_money_결제는_붙지_않는다() throws Exception {
        String cardTid = ready(2200, 0, "CARD");
        approve(cardTid, "order_1")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.card_info.bin").exists())
                .andExpect(jsonPath("$.card_info.card_type").exists())
                .andExpect(jsonPath("$.card_info.install_month").value(Matchers.instanceOf(String.class)))
                .andExpect(jsonPath("$.card_info.kakaopay_purchase_corp").exists());

        repository.clear();
        String moneyTid = readyMoney(2200);
        approve(moneyTid, "order_1")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.card_info").doesNotExist());
    }

    @Test
    void cancel_응답은_금액_객체_네_종류를_각각_다른_의미로_내려준다() throws Exception {
        String tid = readyMoney(10000);
        approve(tid, "order_1").andExpect(status().isOk());

        cancel(tid, "{\"cid\":\"TC0ONETIME\",\"tid\":\"%s\",\"cancel_amount\":4000,\"cancel_tax_free_amount\":0}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aid").exists())
                .andExpect(jsonPath("$.status").value("PART_CANCEL_PAYMENT"))
                .andExpect(jsonPath("$.amount.total").value(10000))
                .andExpect(jsonPath("$.approved_cancel_amount.total").value(4000))
                .andExpect(jsonPath("$.canceled_amount.total").value(4000))
                .andExpect(jsonPath("$.cancel_available_amount.total").value(6000))
                .andExpect(jsonPath("$.canceled_at").value(Matchers.matchesRegex(DATE_FORMAT)));

        // 두 번째 취소: approved_cancel_amount 는 이번 분, canceled_amount 는 누계
        cancel(tid, "{\"cid\":\"TC0ONETIME\",\"tid\":\"%s\",\"cancel_amount\":6000,\"cancel_tax_free_amount\":0}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCEL_PAYMENT"))
                .andExpect(jsonPath("$.approved_cancel_amount.total").value(6000))
                .andExpect(jsonPath("$.canceled_amount.total").value(10000))
                .andExpect(jsonPath("$.cancel_available_amount.total").value(0));
    }

    @Test
    void order_는_최상위에_aid_가_없고_승인과_취소가_payment_action_details_에_쌓인다() throws Exception {
        String tid = readyMoney(10000);
        approve(tid, "order_1").andExpect(status().isOk());
        cancel(tid, "{\"cid\":\"TC0ONETIME\",\"tid\":\"%s\",\"cancel_amount\":3000,\"cancel_tax_free_amount\":0}")
                .andExpect(status().isOk());

        order(tid)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aid").doesNotExist())
                .andExpect(jsonPath("$.approved_cancel_amount").doesNotExist())
                .andExpect(jsonPath("$.status").value("PART_CANCEL_PAYMENT"))
                .andExpect(jsonPath("$.amount.total").value(10000))
                .andExpect(jsonPath("$.canceled_amount.total").value(3000))
                .andExpect(jsonPath("$.cancel_available_amount.total").value(7000))
                .andExpect(jsonPath("$.payment_action_details", Matchers.hasSize(2)))
                .andExpect(jsonPath("$.payment_action_details[0].payment_action_type").value("PAYMENT"))
                .andExpect(jsonPath("$.payment_action_details[0].aid").exists())
                .andExpect(jsonPath("$.payment_action_details[0].amount").value(10000))
                .andExpect(jsonPath("$.payment_action_details[1].payment_action_type").value("CANCEL"))
                .andExpect(jsonPath("$.payment_action_details[1].amount").value(3000));
    }

    @Test
    void order_의_카드정보는_이름도_키도_승인과_다르다() throws Exception {
        String tid = ready(2200, 0, "CARD");
        approve(tid, "order_1").andExpect(status().isOk());

        order(tid)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.selected_card_info.card_bin").exists())
                .andExpect(jsonPath("$.selected_card_info.card_corp_name").exists())
                // 승인의 card_info 는 install_month 가 String("00")인데 여기서는 Integer 다
                .andExpect(jsonPath("$.selected_card_info.install_month").value(Matchers.instanceOf(Integer.class)))
                .andExpect(jsonPath("$.card_info").doesNotExist());
    }

    @Test
    void 같은_tid_재승인은_approval_failure_780() throws Exception {
        String tid = readyMoney(20000);
        approve(tid, "order_1").andExpect(status().isOk());
        approve(tid, "order_1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value(-780))
                .andExpect(jsonPath("$.error_message").value("approval failure!"));
    }

    @Test
    void 없는_tid_승인은_780_없는_tid_취소는_781() throws Exception {
        approve("T_none", "order_1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value(-780));

        // 취소 실패 샘플의 extras 가 "원거래없음"인 그 케이스다
        cancel("T_none",
                "{\"cid\":\"TC0ONETIME\",\"tid\":\"%s\",\"cancel_amount\":1000,\"cancel_tax_free_amount\":0}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value(-781))
                .andExpect(jsonPath("$.error_message").value("cancel failure!"));
    }

    @Test
    void total_amount_를_보냈는데_ready_금액과_다르면_승인이_거절된다() throws Exception {
        String tid = readyMoney(2200);
        mvc.perform(post("/online/v1/payment/approve")
                        .header("Authorization", AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cid":"TC0ONETIME","tid":"%s","partner_order_id":"order_1",
                                 "partner_user_id":"user_1","pg_token":"tok","total_amount":9999}"""
                                .formatted(tid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value(-780));

        // 일치하면 승인된다 (선택 필드라 안 보내도 되는 것은 다른 테스트가 증명한다)
        mvc.perform(post("/online/v1/payment/approve")
                        .header("Authorization", AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cid":"TC0ONETIME","tid":"%s","partner_order_id":"order_1",
                                 "partner_user_id":"user_1","pg_token":"tok","total_amount":2200}"""
                                .formatted(tid)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount.total").value(2200));
    }

    @Test
    void 주문번호가_다르면_승인이_거절된다() throws Exception {
        String tid = readyMoney(20000);
        approve(tid, "order_다름")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value(-780));
    }

    @Test
    void 잔액을_넘는_취소와_0원_취소는_781() throws Exception {
        String tid = readyMoney(5000);
        approve(tid, "order_1").andExpect(status().isOk());

        cancel(tid, "{\"cid\":\"TC0ONETIME\",\"tid\":\"%s\",\"cancel_amount\":6000,\"cancel_tax_free_amount\":0}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value(-781));

        cancel(tid, "{\"cid\":\"TC0ONETIME\",\"tid\":\"%s\",\"cancel_amount\":0,\"cancel_tax_free_amount\":0}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value(-781));
    }

    @Test
    void 비과세가_있는_결제를_전액_취소하면_잔여_금액의_모든_하위키가_0이_된다() throws Exception {
        // 비과세 1000 짜리를 5500씩 두 번(각각 비과세 500) 나눠 전액 취소한다.
        String tid = ready(11000, 1000, "MONEY");
        approve(tid, "order_1").andExpect(status().isOk());

        cancel(tid, "{\"cid\":\"TC0ONETIME\",\"tid\":\"%s\",\"cancel_amount\":5500,\"cancel_tax_free_amount\":500}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancel_available_amount.total").value(5500))
                .andExpect(jsonPath("$.cancel_available_amount.tax_free").value(500));

        cancel(tid, "{\"cid\":\"TC0ONETIME\",\"tid\":\"%s\",\"cancel_amount\":5500,\"cancel_tax_free_amount\":500}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCEL_PAYMENT"))
                .andExpect(jsonPath("$.cancel_available_amount.total").value(0))
                .andExpect(jsonPath("$.cancel_available_amount.tax_free").value(0))
                .andExpect(jsonPath("$.cancel_available_amount.vat").value(0));

        order(tid)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancel_available_amount.total").value(0))
                .andExpect(jsonPath("$.cancel_available_amount.tax_free").value(0))
                .andExpect(jsonPath("$.cancel_available_amount.vat").value(0));
    }

    @Test
    void 취소_구성이_원_결제_구성을_넘으면_거절된다() throws Exception {
        // total 10000 중 비과세 2000, 과세 8000. 과세분을 9000 취소하려 들면 설명 불가능한 상태다.
        String tid = ready(10000, 2000, "MONEY");
        approve(tid, "order_1").andExpect(status().isOk());

        cancel(tid, "{\"cid\":\"TC0ONETIME\",\"tid\":\"%s\",\"cancel_amount\":5000,\"cancel_tax_free_amount\":0}")
                .andExpect(status().isOk());
        cancel(tid, "{\"cid\":\"TC0ONETIME\",\"tid\":\"%s\",\"cancel_amount\":4000,\"cancel_tax_free_amount\":0}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value(-781));

        // 비과세 한도를 넘는 취소도 거절된다
        cancel(tid, "{\"cid\":\"TC0ONETIME\",\"tid\":\"%s\",\"cancel_amount\":3000,\"cancel_tax_free_amount\":2500}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value(-781));

        // 남은 구성(과세 3000 + 비과세 2000)대로면 통과하고, 잔여가 모든 하위키에서 0이 된다
        cancel(tid, "{\"cid\":\"TC0ONETIME\",\"tid\":\"%s\",\"cancel_amount\":5000,\"cancel_tax_free_amount\":2000}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCEL_PAYMENT"))
                .andExpect(jsonPath("$.canceled_amount.total").value(10000))
                .andExpect(jsonPath("$.canceled_amount.tax_free").value(2000))
                .andExpect(jsonPath("$.cancel_available_amount.total").value(0))
                .andExpect(jsonPath("$.cancel_available_amount.tax_free").value(0));
    }

    @Test
    void 전액_취소하면_취소_누계가_원_결제_금액과_일치한다() throws Exception {
        String tid = ready(11000, 1000, "MONEY");
        approve(tid, "order_1").andExpect(status().isOk());

        cancel(tid, "{\"cid\":\"TC0ONETIME\",\"tid\":\"%s\",\"cancel_amount\":5500,\"cancel_tax_free_amount\":500}")
                .andExpect(status().isOk());
        cancel(tid, "{\"cid\":\"TC0ONETIME\",\"tid\":\"%s\",\"cancel_amount\":5500,\"cancel_tax_free_amount\":500}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount.total").value(11000))
                .andExpect(jsonPath("$.amount.tax_free").value(1000))
                .andExpect(jsonPath("$.canceled_amount.total").value(11000))
                .andExpect(jsonPath("$.canceled_amount.tax_free").value(1000))
                // 자동계산 부가세는 반올림으로 원 결제 부가세를 넘길 수 있어 잔여에 맞춰 조정된다
                .andExpect(jsonPath("$.canceled_amount.vat").value(909))
                .andExpect(jsonPath("$.amount.vat").value(909));
    }

    @Test
    void 잘게_쪼갠_전액_취소에서도_부가세_누계가_원_결제와_일치한다() throws Exception {
        // 500원씩 20회. 매회 자동계산은 round(500/11)=45 라 그냥 더하면 900 으로 909 에 9원 모자란다.
        // 초과 방향만 막는 클램프로는 이 미달을 잡지 못한다.
        String tid = readyMoney(10000);
        approve(tid, "order_1").andExpect(status().isOk());

        for (int i = 0; i < 19; i++) {
            cancel(tid, "{\"cid\":\"TC0ONETIME\",\"tid\":\"%s\",\"cancel_amount\":500,\"cancel_tax_free_amount\":0}")
                    .andExpect(status().isOk());
        }
        cancel(tid, "{\"cid\":\"TC0ONETIME\",\"tid\":\"%s\",\"cancel_amount\":500,\"cancel_tax_free_amount\":0}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCEL_PAYMENT"))
                .andExpect(jsonPath("$.amount.vat").value(909))
                .andExpect(jsonPath("$.canceled_amount.total").value(10000))
                .andExpect(jsonPath("$.canceled_amount.vat").value(909));
    }

    @Test
    void 명시한_부가세가_이번_취소_금액을_넘으면_거절된다() throws Exception {
        String tid = readyMoney(10000);
        approve(tid, "order_1").andExpect(status().isOk());

        // 100원 취소에 부가세 909원은 하위키가 총액을 넘는 값이다
        cancel(tid, """
                {"cid":"TC0ONETIME","tid":"%s","cancel_amount":100,
                 "cancel_tax_free_amount":0,"cancel_vat_amount":909}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value(-781));
    }

    @Test
    void ready_의_부가세도_총액_안에_있어야_한다() throws Exception {
        readyRequest("""
                {"cid":"TC0ONETIME","partner_order_id":"order_1","partner_user_id":"user_1",
                 "item_name":"초코파이","quantity":1,"total_amount":10000,"tax_free_amount":0,
                 "vat_amount":999999}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value(-400));

        readyRequest("""
                {"cid":"TC0ONETIME","partner_order_id":"order_1","partner_user_id":"user_1",
                 "item_name":"초코파이","quantity":1,"total_amount":10000,"tax_free_amount":0,
                 "vat_amount":-500}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value(-400));
    }

    @Test
    void 다른_cid_로는_취소도_조회도_할_수_없다() throws Exception {
        String tid = readyMoney(5000);
        approve(tid, "order_1").andExpect(status().isOk());

        cancel(tid, "{\"cid\":\"OTHERCID99\",\"tid\":\"%s\",\"cancel_amount\":1000,\"cancel_tax_free_amount\":0}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value(-731))
                .andExpect(jsonPath("$.error_message").value("invalid cid!"));

        mvc.perform(post("/online/v1/payment/order")
                        .header("Authorization", AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cid\":\"OTHERCID99\",\"tid\":\"%s\"}".formatted(tid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value(-731));
    }

    @Test
    void card_결제_응답에_null_필드가_섞이지_않는다() throws Exception {
        String tid = ready(2200, 0, "CARD");
        MvcResult result = approve(tid, "order_1").andExpect(status().isOk()).andReturn();

        var cardInfo = mapper.readTree(result.getResponse().getContentAsString()).get("card_info");
        cardInfo.propertyNames().forEach(name ->
                org.assertj.core.api.Assertions.assertThat(cardInfo.get(name).isNull())
                        .as("card_info.%s 가 null 로 나갔다 — 규격은 전부 String 이다", name)
                        .isFalse());
    }

    @Test
    void cancel_tax_free_amount_는_규격상_필수다() throws Exception {
        String tid = readyMoney(5000);
        approve(tid, "order_1").andExpect(status().isOk());

        cancel(tid, "{\"cid\":\"TC0ONETIME\",\"tid\":\"%s\",\"cancel_amount\":1000}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value(-400));

        // 비과세가 취소 금액보다 클 수 없다
        cancel(tid, "{\"cid\":\"TC0ONETIME\",\"tid\":\"%s\",\"cancel_amount\":1000,\"cancel_tax_free_amount\":2000}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value(-400));
    }

    @Test
    void 승인_전_결제는_취소할_수_없다() throws Exception {
        String tid = readyMoney(5000);
        cancel(tid, "{\"cid\":\"TC0ONETIME\",\"tid\":\"%s\",\"cancel_amount\":1000,\"cancel_tax_free_amount\":0}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value(-781));
    }

    @Test
    void 필수_필드가_빠지면_400() throws Exception {
        readyRequest("""
                {"cid":"TC0ONETIME","partner_order_id":"order_1","partner_user_id":"user_1",
                 "item_name":"초코파이","quantity":1,"tax_free_amount":0}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value(-400));

        // 비과세가 총액보다 클 수 없다
        readyRequest("""
                {"cid":"TC0ONETIME","partner_order_id":"order_1","partner_user_id":"user_1",
                 "item_name":"초코파이","quantity":1,"total_amount":1000,"tax_free_amount":2000}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value(-400));
    }

    @Test
    void 리다이렉트_주소_세_개는_규격상_필수다() throws Exception {
        // approval_url·cancel_url·fail_url 은 규격의 필수 필드다. 없으면 결제창이
        // 사용자를 어디로 돌려보낼지 알 수 없어 흐름이 끊긴다.
        readyRequest("""
                {"cid":"TC0ONETIME","partner_order_id":"order_1","partner_user_id":"user_1",
                 "item_name":"초코파이","quantity":1,"total_amount":2200,"tax_free_amount":0,
                 "cancel_url":"https://shop.example/c","fail_url":"https://shop.example/f"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value(-400));

        readyRequest("""
                {"cid":"TC0ONETIME","partner_order_id":"order_1","partner_user_id":"user_1",
                 "item_name":"초코파이","quantity":1,"total_amount":2200,"tax_free_amount":0,
                 "approval_url":"https://shop.example/ok","fail_url":"https://shop.example/f"}""")
                .andExpect(status().isBadRequest());

        // http(s) 가 아닌 주소는 돌려보낼 수 없다
        readyRequest("""
                {"cid":"TC0ONETIME","partner_order_id":"order_1","partner_user_id":"user_1",
                 "item_name":"초코파이","quantity":1,"total_amount":2200,"tax_free_amount":0,
                 "approval_url":"javascript:alert(1)","cancel_url":"https://shop.example/c",
                 "fail_url":"https://shop.example/f"}""")
                .andExpect(status().isBadRequest());
    }

    @Test
    void pg_token_없는_승인은_400() throws Exception {
        String tid = readyMoney(2200);
        mvc.perform(post("/online/v1/payment/approve")
                        .header("Authorization", AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"cid":"TC0ONETIME","tid":"%s","partner_order_id":"order_1",
                                 "partner_user_id":"user_1"}""".formatted(tid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value(-400));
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
