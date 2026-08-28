package dev.paylab.mockpg.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

// 사용자가 규모를 정해 돌리는 화면. 화면이 내놓는 판정("이중 판매 없음")이
// 실제 재고와 일치해야 한다 — 화면만 초록불이면 그게 제일 위험하다.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT,
        properties = {"server.port=18193", "logging.level.flow=WARN"})
class LoadTestControllerTest {

    private static final int PORT = 18193;

    @DynamicPropertySource
    static void baseUrl(DynamicPropertyRegistry registry) {
        registry.add("mockpg.public-base-url", () -> "http://127.0.0.1:" + PORT);
    }

    @Autowired
    ProductCatalog catalog;

    HttpClient client;

    @BeforeEach
    void setUp() {
        client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
    }

    private HttpResponse<String> post(String form) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + PORT + "/mock/demo/load"))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(form, StandardCharsets.UTF_8))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void 규모를_정해_돌리면_재고_한도만큼만_팔리고_판정이_실제와_일치한다() throws Exception {
        HttpResponse<String> response =
                post("productId=keyboard&stock=5&users=40&quantity=1");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body())
                .contains("이중 판매 없음")
                .contains("5 → 5 → 0");   // 재고 → 판매 → 남음
        // 화면의 판정과 실제 재고가 어긋나면 안 된다
        assertThat(catalog.stockOf("keyboard")).isZero();
    }

    @Test
    void 재고가_사용자보다_많으면_전원이_산다() throws Exception {
        HttpResponse<String> response = post("productId=mouse&stock=30&users=20&quantity=1");

        assertThat(response.body()).contains("이중 판매 없음").contains("30 → 20 → 10");
        assertThat(catalog.stockOf("mouse")).isEqualTo(10);
    }

    @Test
    void 상한을_넘는_사용자_수는_거절된다() throws Exception {
        HttpResponse<String> response =
                post("productId=keyboard&stock=10&users=" + (LoadRunner.MAX_USERS + 1) + "&quantity=1");

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).contains("동시 사용자는 1~" + LoadRunner.MAX_USERS);
    }

    @Test
    void 없는_상품이나_잘못된_값은_거절된다() throws Exception {
        assertThat(post("productId=없는상품&stock=10&users=10&quantity=1").statusCode()).isEqualTo(400);
        assertThat(post("productId=keyboard&stock=10&users=0&quantity=1").statusCode()).isEqualTo(400);
        assertThat(post("productId=keyboard&stock=-1&users=10&quantity=1").statusCode()).isEqualTo(400);
    }
}
