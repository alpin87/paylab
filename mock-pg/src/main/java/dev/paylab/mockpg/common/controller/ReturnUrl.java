package dev.paylab.mockpg.common.controller;

import java.net.URI;

// 결제창이 사용자를 돌려보낼 주소. 검증하지 않으면 리다이렉트 시점에 터져
// 원인을 알기 어려운 500 이 나고, javascript: 같은 주소가 그대로 실려 나간다.
public final class ReturnUrl {

    private ReturnUrl() {
    }

    public static boolean isValid(String url) {
        if (url == null || url.isBlank()) {
            return false;
        }
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme();
            return ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                    && uri.getHost() != null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
