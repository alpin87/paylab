package dev.paylab.mockpg.toss.controller;

import dev.paylab.mockpg.toss.domain.FaultSettings;
import dev.paylab.mockpg.toss.error.TossErrorCode;
import dev.paylab.mockpg.toss.security.TossSecretKeyFilter;
import dev.paylab.mockpg.toss.service.TossFaultInjector;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

// 토스 API(/v1/*)에만 장애를 주입한다. 컨트롤 엔드포인트(/mock/*)는 대상이 아니다 —
// 장애 중에도 설정 해제가 가능해야 한다.
// SERVER_ERROR 는 처리 전 거절(상태 변화 없음), RESPONSE_DELAY 는 처리 후 응답만 지연.
// 인증 필터보다 뒤에 둔다 — 장애 주입 중에도 라이브 키 거절은 살아 있어야 한다.
@Component
@Order(TossFaultInjectionFilter.ORDER)
public class TossFaultInjectionFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger("flow");

    // 멱등 필터보다 뒤다 — 지연된 첫 요청이 "처리 중"인 동안 재시도가 409 를 받아야 한다
    public static final int ORDER = TossIdempotencyFilter.ORDER + 1;

    private final TossFaultInjector injector;

    public TossFaultInjectionFilter(TossFaultInjector injector) {
        this.injector = injector;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/v1/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        FaultSettings settings = injector.current();
        if (settings == null) {
            chain.doFilter(request, response);
            return;
        }
        switch (settings.fault()) {
            case SERVER_ERROR -> {
                log.info("[fault]   장애 주입: 처리 없이 500 으로 거절");
                TossErrorCode code = TossErrorCode.FAILED_PAYMENT_INTERNAL_SYSTEM_PROCESSING;
                response.setStatus(code.httpStatus);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"code\":\"" + code.name() + "\",\"message\":\"" + code.message + "\"}");
            }
            case RESPONSE_DELAY -> {
                // 응답을 버퍼에 받아둔 뒤 지연이 끝나고 흘려보낸다. 그냥 chain.doFilter 뒤에
                // sleep 하면 본문이 톰캣 출력 버퍼(8KB)를 넘는 순간 이미 나간 뒤라 지연이 무효가 된다.
                log.info("[fault]   장애 주입: 응답을 {}ms 붙잡는다", settings.delayMillis());
                ContentCachingResponseWrapper buffered = new ContentCachingResponseWrapper(response);
                chain.doFilter(request, buffered);
                try {
                    Thread.sleep(settings.delayMillis());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                buffered.copyBodyToResponse();
            }
        }
    }
}
