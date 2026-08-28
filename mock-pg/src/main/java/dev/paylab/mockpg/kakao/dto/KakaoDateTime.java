package dev.paylab.mockpg.kakao.dto;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;

// 카카오 규격의 날짜는 "2023-07-15T21:18:22" — 오프셋·밀리초·Z 가 없다.
// Jackson 기본 LocalDateTime 직렬화는 초가 0이면 초를 생략하므로("...T21:18")
// 포매터를 고정해 문자열로 내보낸다.
final class KakaoDateTime {

    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private KakaoDateTime() {
    }

    static String format(OffsetDateTime at) {
        return at == null ? null : at.toLocalDateTime().format(FORMAT);
    }
}
