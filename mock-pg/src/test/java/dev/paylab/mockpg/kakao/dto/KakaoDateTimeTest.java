package dev.paylab.mockpg.kakao.dto;

import static org.assertj.core.api.Assertions.assertThat;

import dev.paylab.mockpg.kakao.domain.KakaoPayment;
import dev.paylab.mockpg.kakao.domain.KakaoPaymentStatus;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

// 초가 0인 시각은 Jackson 기본 LocalDateTime 직렬화가 초를 생략해 "2023-07-15T21:18" 로 나간다.
// 실제 시각으로 도는 API 테스트로는 이 경계를 잡을 수 없어 여기서 고정한다.
class KakaoDateTimeTest {

    private KakaoPayment paymentAt(OffsetDateTime at) {
        return new KakaoPayment("T1", "TC0ONETIME", "order_1", "user_1", "초코파이", 1, "MONEY",
                2200, 0, 200, 0, 0, 0, KakaoPaymentStatus.SUCCESS_PAYMENT, at, at, null, List.of(), null);
    }

    @Test
    void 초가_0이어도_초를_생략하지_않는다() {
        OffsetDateTime zeroSecond = OffsetDateTime.of(2023, 7, 15, 21, 18, 0, 0, ZoneOffset.ofHours(9));
        ApproveResponse response = ApproveResponse.from(paymentAt(zeroSecond));

        assertThat(response.createdAt()).isEqualTo("2023-07-15T21:18:00");
    }

    @Test
    void 오프셋과_밀리초를_붙이지_않는다() {
        OffsetDateTime withMillis =
                OffsetDateTime.of(2023, 7, 15, 21, 18, 22, 123_000_000, ZoneOffset.ofHours(9));
        ApproveResponse response = ApproveResponse.from(paymentAt(withMillis));

        assertThat(response.approvedAt()).isEqualTo("2023-07-15T21:18:22");
    }
}
