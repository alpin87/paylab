package dev.paylab.mockpg.common.logging;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

// 흐름 로그가 실키 유출 경로가 되면 안 된다 (불변 원칙 1).
// 인증 헤더는 방식만 남기고 값은 버려야 한다.
class FlowLogFilterTest {

    private static final String SECRET = "sk_test_paylab";

    ListAppender<ILoggingEvent> appender;
    ch.qos.logback.classic.Logger logger;

    @BeforeEach
    void setUp() {
        logger = (ch.qos.logback.classic.Logger) LoggerFactory.getLogger("flow");
        logger.setLevel(Level.INFO);
        appender = new ListAppender<>();
        appender.setContext((LoggerContext) LoggerFactory.getILoggerFactory());
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(appender);
    }

    private String messages() {
        return appender.list.stream().map(ILoggingEvent::getFormattedMessage).reduce("", (a, b) -> a + "\n" + b);
    }

    @Test
    void 인증_헤더의_키_값은_로그에_남지_않는다() throws Exception {
        String encoded = Base64.getEncoder()
                .encodeToString((SECRET + ":").getBytes(StandardCharsets.UTF_8));
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/v1/payments/confirm");
        request.addHeader("Authorization", "Basic " + encoded);

        new FlowLogFilter().doFilter(request, new MockHttpServletResponse(), (req, res) -> {
        });

        String logged = messages();
        assertThat(logged).doesNotContain(SECRET);
        assertThat(logged).doesNotContain(encoded);
        // 방식은 남긴다 — 어떤 인증으로 들어왔는지는 흐름을 읽는 데 필요하다
        assertThat(logged).contains("auth=Basic ****");
    }

    @Test
    void 카카오_방식의_키도_마스킹된다() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/online/v1/payment/ready");
        request.addHeader("Authorization", "SECRET_KEY DEV_paylab_mock_key");

        new FlowLogFilter().doFilter(request, new MockHttpServletResponse(), (req, res) -> {
        });

        assertThat(messages()).doesNotContain("DEV_paylab_mock_key").contains("auth=SECRET_KEY ****");
    }

    @Test
    void 요청과_응답_상태가_PG_별_태그와_함께_남는다() throws Exception {
        MockHttpServletRequest toss = new MockHttpServletRequest("POST", "/v1/payments/confirm");
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setStatus(200);
        new FlowLogFilter().doFilter(toss, response, (req, res) -> {
        });

        MockHttpServletRequest kakao = new MockHttpServletRequest("POST", "/online/v1/payment/ready");
        new FlowLogFilter().doFilter(kakao, new MockHttpServletResponse(), (req, res) -> {
        });

        assertThat(messages())
                .contains("[toss ] POST /v1/payments/confirm → 200")
                .contains("[kakao] POST /online/v1/payment/ready");
    }

    @Test
    void 헬스체크는_로그를_덮지_않는다() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/health");
        new FlowLogFilter().doFilter(request, new MockHttpServletResponse(), (req, res) -> {
        });

        assertThat(List.copyOf(appender.list)).isEmpty();
    }
}
