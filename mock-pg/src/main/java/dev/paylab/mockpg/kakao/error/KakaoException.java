package dev.paylab.mockpg.kakao.error;

public class KakaoException extends RuntimeException {

    public final KakaoErrorCode code;

    public KakaoException(KakaoErrorCode code) {
        super(code.errorMessage);
        this.code = code;
    }
}
