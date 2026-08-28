package dev.paylab.mockpg.common.concurrent;

import java.util.concurrent.locks.ReentrantLock;
import org.springframework.stereotype.Component;

// 결제 키 단위 직렬화 지점. 같은 키의 읽기-검증-쓰기가 통째로 한 번에 일어나도록 보장한다.
// 사용법은 표준 락 관용구 그대로다:
//
//     lock.lock(paymentKey);
//     try { ... } finally { lock.unlock(paymentKey); }
//
// 락을 키마다 새로 만들면 맵이 무한히 자라므로 해시로 고정 개수에 나눠 담는다.
// 서로 다른 키가 같은 락을 공유할 수 있지만(약간의 경합) 정확성은 그대로다.
@Component
public class KeyedLock {

    private static final int STRIPES = 256;

    private final ReentrantLock[] locks = new ReentrantLock[STRIPES];

    public KeyedLock() {
        for (int i = 0; i < STRIPES; i++) {
            locks[i] = new ReentrantLock();
        }
    }

    public void lock(String key) {
        lockFor(key).lock();
    }

    public void unlock(String key) {
        lockFor(key).unlock();
    }

    private ReentrantLock lockFor(String key) {
        return locks[Math.floorMod(key.hashCode(), STRIPES)];
    }
}
