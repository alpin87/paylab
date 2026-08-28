package dev.paylab.mockpg.common.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

// 목이 무슨 요청을 받아 무엇으로 답했는지 터미널에 남긴다.
// 데모를 눌러보는 사람이 흐름을 눈으로 따라갈 수 있어야 목의 값이 나온다.
//
// 인증 헤더는 절대 그대로 찍지 않는다 — 로그가 실키 유출 경로가 되면 안 된다(불변 원칙 1).
@Component
@Order(FlowLogFilter.ORDER)
public class FlowLogFilter extends OncePerRequestFilter {

    // 인증·멱등·장애 필터보다 바깥이어야 그들이 만든 응답까지 기록된다
    public static final int ORDER = Ordered.HIGHEST_PRECEDENCE + 10;

    private static final Logger log = LoggerFactory.getLogger("flow");

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        // 헬스 체크는 주기적으로 들어와 로그를 덮는다
        return uri.startsWith("/actuator");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long startedAt = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            long millis = (System.nanoTime() - startedAt) / 1_000_000;
            log.info("{} {} {} → {} ({}ms){}",
                    tag(request.getRequestURI()),
                    request.getMethod(),
                    path(request),
                    response.getStatus(),
                    millis,
                    auth(request));
        }
    }

    private static String tag(String uri) {
        if (uri.startsWith("/v1/")) {
            return "[toss ]";
        }
        if (uri.startsWith("/online/")) {
            return "[kakao]";
        }
        if (uri.startsWith("/mock/demo")) {
            return "[shop ]";
        }
        return "[mock ]";
    }

    private static String path(HttpServletRequest request) {
        String query = request.getQueryString();
        return query == null ? request.getRequestURI() : request.getRequestURI() + "?" + query;
    }

    // 인증 방식만 남기고 키는 버린다
    private static String auth(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header == null) {
            return "";
        }
        int space = header.indexOf(' ');
        return " auth=" + (space < 0 ? header : header.substring(0, space)) + " ****";
    }
}
