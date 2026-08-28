package dev.paylab.mockpg.toss.service;

import dev.paylab.mockpg.toss.domain.Payment;
import dev.paylab.mockpg.toss.domain.WebhookEvent;
import dev.paylab.mockpg.toss.domain.WebhookSettings;
import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

// 설정된 시나리오(정상·중복·역순·지연·유실)대로 PAYMENT_STATUS_CHANGED 웹훅을 쏜다.
// 단일 스레드 executor 가 발송을 직렬화한다 — 시나리오의 순서 보장은 전부 이 지점에 기댄다.
@Service
public class TossWebhookDispatcher {

    private static final Logger log = LoggerFactory.getLogger("flow");

    private static final DateTimeFormatter CREATED_AT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSSSS");

    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final HttpClient httpClient = HttpClient.newHttpClient();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final AtomicReference<WebhookSettings> settings = new AtomicReference<>();
    // 역순 대기열은 paymentKey 단위다 — 전역 버퍼로 두면 무관한 두 결제가 짝지어진다.
    // executor 스레드에서만 접근한다 (reset 도 executor 를 거친다)
    private final Map<String, Payment> reversedPending = new HashMap<>();

    public TossWebhookDispatcher(ObjectMapper objectMapper, Clock clock) {
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public void configure(WebhookSettings newSettings) {
        settings.set(newSettings);
    }

    public void reset() {
        settings.set(null);
        executor.execute(reversedPending::clear);
    }

    public void paymentChanged(Payment payment) {
        if (settings.get() == null) {
            return;
        }
        // 설정은 발송 직전에 다시 읽는다 — 그래야 reset 이 아직 큐에 남은 발송까지 취소한다.
        executor.execute(() -> {
            WebhookSettings current = settings.get();
            if (current != null) {
                dispatch(current, payment);
            }
        });
    }

    private void dispatch(WebhookSettings s, Payment payment) {
        log.info("[hook ]   웹훅 시나리오 {} paymentKey={} → {}",
                s.scenario(), payment.paymentKey(), s.targetUrl());
        switch (s.scenario()) {
            case DROPPED -> {
            }
            case NORMAL -> send(s.targetUrl(), eventBody(payment), newTransmissionId(), 0);
            case DUPLICATE -> {
                // 수신측이 중복을 겪는 상황을 강제로 만든다. 실물은 200 을 받으면 재전송하지 않으므로
                // 이 중복 자체는 실물 동작이 아니고, 재전송의 형태(같은 이벤트·같은 transmission-id·
                // retried-count 증가)만 실물을 따른다.
                String body = eventBody(payment);
                String transmissionId = newTransmissionId();
                send(s.targetUrl(), body, transmissionId, 0);
                send(s.targetUrl(), body, transmissionId, 1);
            }
            case DELAYED -> {
                sleep(s.delayMillis());
                send(s.targetUrl(), eventBody(payment), newTransmissionId(), 0);
            }
            case REVERSED -> {
                // 같은 paymentKey 의 다음 이벤트가 올 때까지 붙잡았다가 둘을 뒤집어 보낸다.
                // 이벤트가 하나뿐인 결제(승인만 하고 취소가 없는 건)는 발송되지 않는다.
                Payment held = reversedPending.remove(payment.paymentKey());
                if (held == null) {
                    reversedPending.put(payment.paymentKey(), payment);
                } else {
                    send(s.targetUrl(), eventBody(payment), newTransmissionId(), 0);
                    send(s.targetUrl(), eventBody(held), newTransmissionId(), 0);
                }
            }
        }
    }

    private String eventBody(Payment payment) {
        String createdAt = OffsetDateTime.now(clock).toLocalDateTime().format(CREATED_AT);
        return objectMapper.writeValueAsString(new WebhookEvent("PAYMENT_STATUS_CHANGED", createdAt, payment));
    }

    private void send(String targetUrl, String body, String transmissionId, int retriedCount) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        HttpRequest request = HttpRequest.newBuilder(URI.create(targetUrl))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("tosspayments-webhook-transmission-id", transmissionId)
                .header("tosspayments-webhook-transmission-time", now.toString())
                .header("tosspayments-webhook-transmission-retried-count", String.valueOf(retriedCount))
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        try {
            httpClient.send(request, HttpResponse.BodyHandlers.discarding());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            // 수신측 실패·타임아웃에 대한 재전송 정책은 A2 범위 밖 — 발송 시도 자체가 시나리오의 전부다
        }
    }

    private void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private String newTransmissionId() {
        return UUID.randomUUID().toString();
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
        httpClient.close();
    }
}
