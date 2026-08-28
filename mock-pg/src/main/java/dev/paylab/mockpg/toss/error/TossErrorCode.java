package dev.paylab.mockpg.toss.error;

// 코드 문자열과 HTTP 상태는 토스페이먼츠 개발자센터 에러 목록 기준.
// 실 샌드박스 응답과의 전수 대조(A1)는 규격 대조 테스트에서 수행한다.
public enum TossErrorCode {
    UNAUTHORIZED_KEY(401, "인증되지 않은 시크릿 키 혹은 클라이언트 키 입니다."),
    NOT_FOUND_PAYMENT(404, "존재하지 않는 결제 정보 입니다."),
    ALREADY_PROCESSED_PAYMENT(400, "이미 처리된 결제 입니다."),
    NOT_CANCELABLE_AMOUNT(403, "취소 할 수 없는 금액 입니다."),
    NOT_CANCELABLE_PAYMENT(403, "취소 할 수 없는 결제 입니다."),
    INVALID_REQUEST(400, "잘못된 요청입니다."),
    FAILED_PAYMENT_INTERNAL_SYSTEM_PROCESSING(500, "결제가 완료되지 않았어요. 다시 시도해주세요."),
    // 멱등키 관련 — 공식 문서의 멱등 에러는 이 둘뿐이다 (에러 코드 레퍼런스에는 실려 있지 않고
    // "인증 및 기타 헤더 설정" 페이지에만 있다)
    INVALID_IDEMPOTENCY_KEY(400, "멱등키는 300자 이하여야 합니다."),
    IDEMPOTENT_REQUEST_PROCESSING(409, "이전 멱등 요청이 처리중입니다.");

    public final int httpStatus;
    public final String message;

    TossErrorCode(int httpStatus, String message) {
        this.httpStatus = httpStatus;
        this.message = message;
    }
}
