package dev.paylab.mockpg.toss;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sun.net.httpserver.HttpServer;
import dev.paylab.mockpg.toss.repository.TossPaymentRepository;
import dev.paylab.mockpg.toss.security.TossSecretKeyFilter;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

// 웹훅은 목 서버가 밖으로 쏘는 HTTP 다 — MockMvc 로는 검증할 수 없어
// JDK 내장 HttpServer 를 실수신 서버로 띄워 실제 전송을 검증한다.
@SpringBootTest
class TossWebhookTest {

    static final String AUTH =
            "Basic " + Base64.getEncoder().encodeToString("sk_test_paylab:".getBytes(StandardCharsets.UTF_8));

    record ReceivedWebhook(String transmissionId, String transmissionTime, String retriedCount,
                           String body, long receivedAtNanos) {}

    MockMvc mvc;
    HttpServer receiver;
    List<ReceivedWebhook> received;

    @Autowired
    WebApplicationContext context;

    @Autowired
    TossSecretKeyFilter secretKeyFilter;

    @Autowired
    TossPaymentRepository repository;

    @Autowired
    ObjectMapper objectMapper;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(secretKeyFilter)
                .build();
        repository.clear();
        mvc.perform(delete("/mock/toss/webhook-settings")).andExpect(status().isOk());

        received = new CopyOnWriteArrayList<>();
        receiver = HttpServer.create(new InetSocketAddress(0), 0);
        receiver.createContext("/webhook", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            received.add(new ReceivedWebhook(
                    exchange.getRequestHeaders().getFirst("tosspayments-webhook-transmission-id"),
                    exchange.getRequestHeaders().getFirst("tosspayments-webhook-transmission-time"),
                    exchange.getRequestHeaders().getFirst("tosspayments-webhook-transmission-retried-count"),
                    body, System.nanoTime()));
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        receiver.start();
    }

    @AfterEach
    void tearDown() throws Exception {
        // 설정을 되돌리지 않으면 컨텍스트를 공유하는 다른 테스트의 승인·취소가
        // 죽은 포트로 발송을 계속한다.
        mvc.perform(delete("/mock/toss/webhook-settings")).andExpect(status().isOk());
        receiver.stop(0);
    }

    private void configure(String scenario, long delayMillis) throws Exception {
        String targetUrl = "http://127.0.0.1:" + receiver.getAddress().getPort() + "/webhook";
        mvc.perform(post("/mock/toss/webhook-settings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetUrl\":\"%s\",\"scenario\":\"%s\",\"delayMillis\":%d}"
                                .formatted(targetUrl, scenario, delayMillis)))
                .andExpect(status().isOk());
    }

    private void confirm(String paymentKey, String orderId, long amount) throws Exception {
        mvc.perform(post("/v1/payments/confirm")
                        .header("Authorization", AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentKey\":\"%s\",\"orderId\":\"%s\",\"amount\":%d}"
                                .formatted(paymentKey, orderId, amount)))
                .andExpect(status().isOk());
    }

    private void cancelAll(String paymentKey) throws Exception {
        mvc.perform(post("/v1/payments/" + paymentKey + "/cancel")
                        .header("Authorization", AUTH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cancelReason\":\"취소\"}"))
                .andExpect(status().isOk());
    }

    private void awaitReceived(int count) throws InterruptedException {
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (received.size() < count) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("웹훅 %d건 대기 시간 초과 (수신 %d건)".formatted(count, received.size()));
            }
            Thread.sleep(20);
        }
    }

    @Test
    void 정상_시나리오는_규격_페이로드와_전송_헤더로_정확히_1회_발송된다() throws Exception {
        configure("NORMAL", 0);
        confirm("pay_wh1", "order_wh1", 10000);
        awaitReceived(1);
        Thread.sleep(200);
        assertThat(received).hasSize(1);

        ReceivedWebhook webhook = received.get(0);
        assertThat(webhook.transmissionId()).isNotBlank();
        assertThat(webhook.transmissionTime()).isNotBlank();
        assertThat(webhook.retriedCount()).isEqualTo("0");

        JsonNode json = objectMapper.readTree(webhook.body());
        assertThat(json.path("eventType").asString()).isEqualTo("PAYMENT_STATUS_CHANGED");
        assertThat(json.path("createdAt").asString())
                .matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{6}");
        assertThat(json.path("data").path("paymentKey").asString()).isEqualTo("pay_wh1");
        assertThat(json.path("data").path("status").asString()).isEqualTo("DONE");
        assertThat(json.path("data").path("totalAmount").asLong()).isEqualTo(10000);
    }

    @Test
    void 중복_시나리오는_같은_transmission_id로_retried_count만_증가해_2회_온다() throws Exception {
        configure("DUPLICATE", 0);
        confirm("pay_wh2", "order_wh2", 10000);
        awaitReceived(2);

        assertThat(received.get(0).transmissionId()).isEqualTo(received.get(1).transmissionId());
        assertThat(received.get(0).retriedCount()).isEqualTo("0");
        assertThat(received.get(1).retriedCount()).isEqualTo("1");
        assertThat(received.get(0).body()).isEqualTo(received.get(1).body());
    }

    @Test
    void 역순_시나리오는_취소_웹훅이_승인_웹훅보다_먼저_도착한다() throws Exception {
        configure("REVERSED", 0);
        confirm("pay_wh3", "order_wh3", 10000);
        cancelAll("pay_wh3");
        awaitReceived(2);

        JsonNode first = objectMapper.readTree(received.get(0).body());
        JsonNode second = objectMapper.readTree(received.get(1).body());
        assertThat(first.path("data").path("status").asString()).isEqualTo("CANCELED");
        assertThat(second.path("data").path("status").asString()).isEqualTo("DONE");
    }

    @Test
    void 지연_시나리오는_설정한_시간이_지난_뒤에_도착한다() throws Exception {
        configure("DELAYED", 400);
        long before = System.nanoTime();
        confirm("pay_wh4", "order_wh4", 10000);
        awaitReceived(1);

        long elapsedMillis = (received.get(0).receivedAtNanos() - before) / 1_000_000;
        assertThat(elapsedMillis).isGreaterThanOrEqualTo(400);
    }

    @Test
    void 잘못된_수신_URL_은_설정_시점에_거절된다() throws Exception {
        // 설정에서 거르지 않으면 승인 시점에 발송 스레드에서 터져 원인을 알기 어려운 예외만 남는다
        mvc.perform(post("/mock/toss/webhook-settings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetUrl\":\"h t t p://안 되는 주소\",\"scenario\":\"NORMAL\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        mvc.perform(post("/mock/toss/webhook-settings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetUrl\":\"\",\"scenario\":\"NORMAL\"}"))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/mock/toss/webhook-settings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetUrl\":\"http://127.0.0.1:1/hook\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 유실_시나리오는_아무것도_발송되지_않는다() throws Exception {
        configure("DROPPED", 0);
        confirm("pay_wh5", "order_wh5", 10000);
        Thread.sleep(300);
        assertThat(received).isEmpty();

        // 양성 대조군: 같은 수신 경로로 NORMAL 은 도착한다.
        // 이게 없으면 디스패처가 통째로 고장 나도 위 단언이 통과한다.
        configure("NORMAL", 0);
        confirm("pay_wh5b", "order_wh5b", 10000);
        awaitReceived(1);
        assertThat(objectMapper.readTree(received.get(0).body()).path("data").path("paymentKey").asString())
                .isEqualTo("pay_wh5b");
    }

    @Test
    void 역순_시나리오는_무관한_두_결제를_짝짓지_않는다() throws Exception {
        configure("REVERSED", 0);
        confirm("pay_wh6", "order_wh6", 10000);
        confirm("pay_wh7", "order_wh7", 10000);
        Thread.sleep(300);
        // 서로 다른 결제의 이벤트 1건씩이므로 짝이 만들어지면 안 된다
        assertThat(received).isEmpty();

        // 각 결제의 두 번째 이벤트가 오면 그 결제 안에서만 뒤집힌다
        cancelAll("pay_wh6");
        awaitReceived(2);
        assertThat(received).allSatisfy(webhook ->
                assertThat(objectMapper.readTree(webhook.body()).path("data").path("paymentKey").asString())
                        .isEqualTo("pay_wh6"));
        assertThat(objectMapper.readTree(received.get(0).body()).path("data").path("status").asString())
                .isEqualTo("CANCELED");
    }
}
