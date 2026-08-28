package dev.paylab.mockpg.toss.controller;

import dev.paylab.mockpg.common.concurrent.KeyedLock;
import dev.paylab.mockpg.toss.domain.IdempotencyRecord;
import dev.paylab.mockpg.toss.error.TossErrorCode;
import dev.paylab.mockpg.toss.repository.TossIdempotencyRepository;
import dev.paylab.mockpg.toss.security.TossSecretKeyFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

// 토스 멱등키 규격 (toss/GUIDE.md):
//   - 헤더 Idempotency-Key, POST 에만 적용, GET 에서는 무시된다
//   - 스코프는 멱등키 + API 키 + API 주소 + HTTP 메서드 4-튜플 (요청 본문은 포함되지 않는다)
//   - 같은 요청이 다시 오면 실제 처리 없이 최초 응답을 그대로 재생한다
//   - 최초 요청이 처리 중이면 409 IDEMPOTENT_REQUEST_PROCESSING
//   - 키가 300자를 넘으면 400 INVALID_IDEMPOTENCY_KEY
//
// 인증 뒤에 온다 — 스코프에 API 키가 들어가므로 인증이 먼저 끝나야 한다.
// 장애 주입보다는 앞에 둔다 — 그래야 지연된 첫 요청이 "처리 중"인 동안 재시도가 409 를 받는다.
@Component
@Order(TossIdempotencyFilter.ORDER)
public class TossIdempotencyFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger("flow");

    public static final int ORDER = TossSecretKeyFilter.ORDER + 1;
    static final String HEADER = "Idempotency-Key";
    private static final int MAX_KEY_LENGTH = 300;

    private final TossIdempotencyRepository repository;
    private final KeyedLock lock;
    private final Clock clock;

    public TossIdempotencyFilter(TossIdempotencyRepository repository, KeyedLock lock, Clock clock) {
        this.repository = repository;
        this.lock = lock;
        this.clock = clock;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // POST 가 아니면 헤더가 있어도 무시한다 (규격)
        return !request.getRequestURI().startsWith("/v1/") || !"POST".equals(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String idempotencyKey = request.getHeader(HEADER);
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            chain.doFilter(request, response);
            return;
        }
        if (idempotencyKey.length() > MAX_KEY_LENGTH) {
            writeError(response, TossErrorCode.INVALID_IDEMPOTENCY_KEY);
            return;
        }

        String scopeKey = TossIdempotencyRepository.scopeKey(
                Optional.ofNullable(request.getHeader("Authorization")).orElse(""),
                request.getMethod(), request.getRequestURI(), idempotencyKey);

        // 조회와 "처리 중" 표시가 한 번에 일어나야 두 요청이 동시에 처리에 들어가지 않는다
        IdempotencyRecord existing;
        lock.lock(scopeKey);
        try {
            existing = repository.find(scopeKey).orElse(null);
            if (existing == null) {
                repository.save(scopeKey, IdempotencyRecord.inProgress(OffsetDateTime.now(clock)));
            }
        } finally {
            lock.unlock(scopeKey);
        }

        if (existing != null) {
            if (existing.state() == IdempotencyRecord.State.IN_PROGRESS) {
                log.info("[idem ]   앞선 요청이 처리 중 → 409 (멱등키 있음)");
                writeError(response, TossErrorCode.IDEMPOTENT_REQUEST_PROCESSING);
            } else {
                log.info("[idem ]   같은 멱등키 → 최초 응답 재생 (실제 처리 안 함, {} 재생)",
                        existing.httpStatus());
                replay(response, existing);
            }
            return;
        }

        // 실제 처리는 락 밖에서 한다 — 처리 중인 동안 들어온 재요청이 409 를 받아야 하기 때문이다
        ContentCachingResponseWrapper captured = new ContentCachingResponseWrapper(response);
        boolean completed = false;
        try {
            chain.doFilter(request, captured);
            String body = new String(captured.getContentAsByteArray(), StandardCharsets.UTF_8);
            lock.lock(scopeKey);
            try {
                repository.find(scopeKey)
                        .map(record -> record.completed(captured.getStatus(), captured.getContentType(), body))
                        .ifPresent(record -> repository.save(scopeKey, record));
            } finally {
                lock.unlock(scopeKey);
            }
            completed = true;
            captured.copyBodyToResponse();
        } finally {
            // 처리가 응답을 남기지 못하고 터졌다면 "처리 중" 표시를 지운다.
            // 안 지우면 그 멱등키가 TTL(15일) 내내 409 에 갇혀 재시도 자체가 불가능해진다.
            // 409 의 해제 조건은 규격에 없어 이 처리는 목의 판단이다 (toss/GUIDE.md).
            if (!completed) {
                lock.lock(scopeKey);
                try {
                    repository.remove(scopeKey);
                } finally {
                    lock.unlock(scopeKey);
                }
            }
        }
    }

    private void replay(HttpServletResponse response, IdempotencyRecord record) throws IOException {
        response.setStatus(record.httpStatus());
        if (record.contentType() != null) {
            response.setContentType(record.contentType());
        }
        if (record.body() != null) {
            // 저장한 바이트를 그대로 내보낸다. getWriter() 로 쓰면 응답의 문자 인코딩이
            // 지정돼 있지 않을 때 ISO-8859-1 로 떨어져 한글이 '?' 로 깨진다.
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getOutputStream().write(record.body().getBytes(StandardCharsets.UTF_8));
        }
    }

    private void writeError(HttpServletResponse response, TossErrorCode code) throws IOException {
        response.setStatus(code.httpStatus);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(
                "{\"code\":\"" + code.name() + "\",\"message\":\"" + code.message + "\"}");
    }
}
