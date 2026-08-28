package dev.paylab.mockpg.common.logging;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.Consumer;
import org.springframework.stereotype.Component;

// 최근 흐름 로그를 담아두고, 보고 있는 화면들에 실시간으로 밀어준다.
// 터미널을 따로 띄우지 않고 브라우저에서 흐름을 좇을 수 있게 하는 것이 목적이다.
//
// 상시 구동을 전제로 하므로 줄 수에 상한을 둔다 — 로그가 메모리를 채우면 안 된다.
@Component
public class LogBuffer {

    private static final int CAPACITY = 500;

    private final Deque<String> lines = new ArrayDeque<>();
    private final Set<Consumer<String>> listeners = new CopyOnWriteArraySet<>();

    public void append(String line) {
        synchronized (lines) {
            lines.addLast(line);
            while (lines.size() > CAPACITY) {
                lines.removeFirst();
            }
        }
        // 보내다 실패한 구독자는 알아서 정리된다 (구독 쪽에서 해제)
        for (Consumer<String> listener : listeners) {
            try {
                listener.accept(line);
            } catch (RuntimeException e) {
                listeners.remove(listener);
            }
        }
    }

    public List<String> recent() {
        synchronized (lines) {
            return List.copyOf(lines);
        }
    }

    public void subscribe(Consumer<String> listener) {
        listeners.add(listener);
    }

    public void unsubscribe(Consumer<String> listener) {
        listeners.remove(listener);
    }

    public void clear() {
        synchronized (lines) {
            lines.clear();
        }
    }
}
