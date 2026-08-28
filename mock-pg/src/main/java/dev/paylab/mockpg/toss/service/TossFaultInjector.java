package dev.paylab.mockpg.toss.service;

import dev.paylab.mockpg.toss.domain.FaultSettings;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Service;

// 장애 설정 보관소. 실제 개입(5xx·지연)은 TossFaultInjectionFilter 가 한다.
@Service
public class TossFaultInjector {

    private final AtomicReference<FaultSettings> settings = new AtomicReference<>();

    public void configure(FaultSettings newSettings) {
        settings.set(newSettings);
    }

    public void reset() {
        settings.set(null);
    }

    public FaultSettings current() {
        return settings.get();
    }
}
