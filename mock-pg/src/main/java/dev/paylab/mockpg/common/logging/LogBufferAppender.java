package dev.paylab.mockpg.common.logging;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import jakarta.annotation.PostConstruct;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

// flow 로거의 출력을 가로채 LogBuffer 로 흘려보낸다.
// 각 지점에서 로그를 두 번 쓰게 하지 않으려고 로깅 프레임워크 쪽에 한 번만 붙인다.
@Component
public class LogBufferAppender extends AppenderBase<ILoggingEvent> {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    private final LogBuffer buffer;

    public LogBufferAppender(LogBuffer buffer) {
        this.buffer = buffer;
    }

    @PostConstruct
    void attach() {
        ch.qos.logback.classic.Logger flow =
                (ch.qos.logback.classic.Logger) LoggerFactory.getLogger("flow");
        setContext(flow.getLoggerContext());
        setName("log-buffer");
        // 재기동·컨텍스트 재생성 시 두 번 붙지 않게 한다
        flow.detachAppender("log-buffer");
        start();
        flow.addAppender(this);
    }

    @Override
    protected void append(ILoggingEvent event) {
        buffer.append(LocalTime.now().format(TIME) + " " + event.getFormattedMessage());
    }
}
