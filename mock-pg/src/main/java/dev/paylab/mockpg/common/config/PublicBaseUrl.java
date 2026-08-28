package dev.paylab.mockpg.common.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

// 목이 바깥에 알려주는 자기 주소. 결제창 주소를 응답에 실어야 하는데(카카오 next_redirect_*),
// 나스·컨테이너 뒤에서는 프록시가 붙은 공개 주소가 내부 포트와 다르므로 설정으로 뺀다.
@Component
public class PublicBaseUrl {

    private final String value;

    public PublicBaseUrl(@Value("${mockpg.public-base-url:http://localhost:8090}") String value) {
        this.value = value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    public String resolve(String path) {
        return value + path;
    }
}
