package dev.paylab.mockpg.common.logging;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

// 브라우저에서 서버 로그를 보는 터미널 화면.
// 결제창을 눌러가며 무슨 일이 일어나는지 같은 화면에서 좇을 수 있게 한다.
@RestController
public class LogViewController {

    private static final MediaType HTML_UTF8 =
            new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8);
    // 브라우저는 SSE 연결이 끊기면 자동으로 다시 붙는다. 무한 대기로 두면 자원이 새므로 상한을 준다.
    private static final long STREAM_TIMEOUT_MILLIS = 30 * 60 * 1000L;

    private final LogBuffer buffer;

    public LogViewController(LogBuffer buffer) {
        this.buffer = buffer;
    }

    @GetMapping(value = "/mock/demo/logs", produces = "text/html;charset=UTF-8")
    public ResponseEntity<String> page() {
        return ResponseEntity.ok().contentType(HTML_UTF8).body(LogViewPage.render(buffer.recent()));
    }

    // 페이지를 옮겨와도 직전 흐름이 이어져 보이게 하는 용도
    @GetMapping(value = "/mock/demo/logs/recent", produces = MediaType.APPLICATION_JSON_VALUE)
    public java.util.List<String> recent() {
        return buffer.recent();
    }

    @GetMapping(value = "/mock/demo/logs/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream() {
        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MILLIS);
        Consumer<String> listener = line -> {
            try {
                emitter.send(SseEmitter.event().data(line));
            } catch (IOException e) {
                // 화면이 닫혔다 — 구독을 끊는 것이 정상 종료다
                throw new IllegalStateException(e);
            }
        };
        buffer.subscribe(listener);
        emitter.onCompletion(() -> buffer.unsubscribe(listener));
        emitter.onTimeout(() -> buffer.unsubscribe(listener));
        emitter.onError(error -> buffer.unsubscribe(listener));
        return emitter;
    }

    @PostMapping("/mock/demo/logs/clear")
    public ResponseEntity<Void> clear() {
        buffer.clear();
        return ResponseEntity.noContent().build();
    }
}
