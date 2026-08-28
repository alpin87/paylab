package dev.paylab.mockpg.common;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.paylab.mockpg.toss.security.TossSecretKeyFilter;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

// 목이 받아들일 키 접두어는 배포 환경마다 환경변수로 바꿀 수 있어야 한다
// (실키가 목으로 흘러드는 것을 막는 장치이므로 하드코딩해두면 환경별로 조일 수 없다).
@SpringBootTest
@TestPropertySource(properties = "mockpg.toss.accepted-key-prefix=sk_nas_")
class ConfigurableKeyPrefixTest {

    MockMvc mvc;

    @Autowired
    WebApplicationContext context;

    @Autowired
    TossSecretKeyFilter secretKeyFilter;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(secretKeyFilter).build();
    }

    private String basic(String key) {
        return "Basic " + Base64.getEncoder().encodeToString((key + ":").getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void 설정한_접두어의_키만_통과한다() throws Exception {
        // 설정을 바꿨으므로 기본 접두어는 이제 거절된다
        mvc.perform(get("/v1/payments/none").header("Authorization", basic("sk_test_paylab")))
                .andExpect(status().isUnauthorized());

        // 설정한 접두어는 인증을 통과한다 (결제가 없으니 404 — 401 이 아니라는 것이 요점)
        mvc.perform(get("/v1/payments/none").header("Authorization", basic("sk_nas_paylab")))
                .andExpect(status().isNotFound());
    }
}
