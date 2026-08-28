package dev.paylab.mockpg.kakao.security;

import dev.paylab.mockpg.kakao.error.KakaoErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

// 카카오페이 방식: Authorization: SECRET_KEY {secretKey}
// 목 서버는 개발용 접두어(기본 DEV) 키만 받는다. 운영 키가 들어오면 사고 방지를 위해 거절한다.
// 접두어는 설정으로 뺀다 — 실키가 목으로 흘러드는 것을 배포 환경마다 다르게 막을 수 있어야 한다.
@Component
public class KakaoSecretKeyFilter extends OncePerRequestFilter {

    private final String acceptedKeyPrefix;

    public KakaoSecretKeyFilter(@Value("${mockpg.kakao.accepted-key-prefix:DEV}") String acceptedKeyPrefix) {
        this.acceptedKeyPrefix = acceptedKeyPrefix;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/online/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("SECRET_KEY ")) {
            reject(response);
            return;
        }
        String key = header.substring("SECRET_KEY ".length()).trim();
        if (!key.startsWith(acceptedKeyPrefix) || key.length() < 8) {
            reject(response);
            return;
        }
        chain.doFilter(request, response);
    }

    private void reject(HttpServletResponse response) throws IOException {
        response.setStatus(KakaoErrorCode.UNAUTHORIZED.httpStatus);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"error_code\":" + KakaoErrorCode.UNAUTHORIZED.errorCode
                + ",\"error_message\":\"" + KakaoErrorCode.UNAUTHORIZED.errorMessage + "\"}");
    }
}
