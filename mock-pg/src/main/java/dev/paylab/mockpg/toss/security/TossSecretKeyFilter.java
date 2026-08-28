package dev.paylab.mockpg.toss.security;

import dev.paylab.mockpg.toss.error.TossErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

// 토스 방식 그대로: Authorization: Basic base64("{secretKey}:")
// 목 서버는 테스트 키(sk_test_*)만 받는다. 라이브 키가 들어오면 사고 방지를 위해 거절한다.
// 어떤 장애가 주입돼 있든 이 거절이 먼저다 — 필터 순서를 우연에 맡기지 않는다.
@Component
@Order(TossSecretKeyFilter.ORDER)
public class TossSecretKeyFilter extends OncePerRequestFilter {

    public static final int ORDER = Ordered.HIGHEST_PRECEDENCE + 100;

    private final String acceptedKeyPrefix;

    public TossSecretKeyFilter(
            @org.springframework.beans.factory.annotation.Value("${mockpg.toss.accepted-key-prefix:sk_test_}")
            String acceptedKeyPrefix) {
        this.acceptedKeyPrefix = acceptedKeyPrefix;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/v1/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Basic ")) {
            reject(response);
            return;
        }
        String decoded;
        try {
            decoded = new String(Base64.getDecoder().decode(header.substring(6)), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            reject(response);
            return;
        }
        if (!decoded.startsWith(acceptedKeyPrefix) || !decoded.endsWith(":")) {
            reject(response);
            return;
        }
        chain.doFilter(request, response);
    }

    private void reject(HttpServletResponse response) throws IOException {
        response.setStatus(TossErrorCode.UNAUTHORIZED_KEY.httpStatus);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":\"UNAUTHORIZED_KEY\",\"message\":\""
                + TossErrorCode.UNAUTHORIZED_KEY.message + "\"}");
    }
}
