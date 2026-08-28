package dev.paylab.mockpg.kakao.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.paylab.mockpg.common.config.PublicBaseUrl;
import dev.paylab.mockpg.kakao.domain.KakaoPayment;

// 규격상 필드는 이 5개뿐이다 — aid·sid·status 가 없다.
public record ReadyResponse(
        String tid,
        @JsonProperty("next_redirect_app_url") String nextRedirectAppUrl,
        @JsonProperty("next_redirect_mobile_url") String nextRedirectMobileUrl,
        @JsonProperty("next_redirect_pc_url") String nextRedirectPcUrl,
        @JsonProperty("created_at") String createdAt
) {

    // 실물은 mockup-pg-web.kakao.com 을 가리키지만, 목에서는 목 자신의 결제창을 가리켜야
    // 흐름이 이어진다. 세 주소가 같은 화면인 것도 목의 단순화다 (kakao/GUIDE.md).
    public static ReadyResponse from(KakaoPayment payment, PublicBaseUrl baseUrl) {
        String checkout = baseUrl.resolve("/mock/kakao/checkout/" + payment.tid());
        return new ReadyResponse(
                payment.tid(),
                checkout,
                checkout,
                checkout,
                KakaoDateTime.format(payment.createdAt()));
    }
}
