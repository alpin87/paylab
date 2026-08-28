package dev.paylab.mockpg.testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.DockerClientFactory;

class MockPgContainerTest {

    @BeforeAll
    static void dockerRequired() {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable(),
                "Docker 없는 환경에서는 이 증명을 건너뛴다");
    }

    static final String AUTH =
            "Basic " + Base64.getEncoder().encodeToString("sk_test_paylab:".getBytes(StandardCharsets.UTF_8));

    @Test
    void 컨테이너가_한_줄로_뜨고_토스_승인_API가_동작한다() throws Exception {
        try (MockPgContainer mockPg = new MockPgContainer()) {
            mockPg.start();

            HttpClient client = HttpClient.newHttpClient();
            HttpResponse<String> confirm = client.send(
                    HttpRequest.newBuilder(URI.create(mockPg.baseUrl() + "/v1/payments/confirm"))
                            .header("Authorization", AUTH)
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(
                                    "{\"paymentKey\":\"pay_tc\",\"orderId\":\"order_tc\",\"amount\":1000}"))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());

            assertThat(confirm.statusCode()).isEqualTo(200);
            assertThat(confirm.body()).contains("\"status\":\"DONE\"");

            HttpResponse<String> unauthorized = client.send(
                    HttpRequest.newBuilder(URI.create(mockPg.baseUrl() + "/v1/payments/pay_tc")).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(unauthorized.statusCode()).isEqualTo(401);
        }
    }
}
