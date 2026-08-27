package dev.paylab.mockpg.toss.error;

// 코드 문자열과 HTTP 상태는 토스페이먼츠 개발자센터 에러 목록 기준.
// 실 샌드박스 응답과의 전수 대조(A1)는 규격 대조 테스트에서 수행한다.
public enum TossErrorCode {
    UNAUTHORIZED_KEY(401, "인증되지 않은 시크릿 키 혹은 클라이언트 키 입니다."),
    NOT_FOUND_PAYMENT(404, "존재하지 않는 결제 정보 입니다."),
    ALREADY_PROCESSED_PAYMENT(400, "이미 처리된 결제 입니다."),
    NOT_CANCELABLE_AMOUNT(403, "취소 할 수 없는 금액 입니다."),
    INVALID_REQUEST(400, "잘못된 요청입니다.");

    public final int httpStatus;
    public final String message;

    TossErrorCode(int httpStatus, String message) {
        this.httpStatus = httpStatus;
        this.message = message;
    }
}
