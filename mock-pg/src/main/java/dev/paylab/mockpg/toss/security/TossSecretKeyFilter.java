package dev.paylab.mockpg.toss.security;

import dev.paylab.mockpg.toss.error.TossErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

// 토스 방식 그대로: Authorization: Basic base64("{secretKey}:")
// 목 서버는 테스트 키(sk_test_*)만 받는다. 라이브 키가 들어오면 사고 방지를 위해 거절한다.
@Component
public class TossSecretKeyFilter extends OncePerRequestFilter {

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
        if (!decoded.startsWith("sk_test_") || !decoded.endsWith(":")) {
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
