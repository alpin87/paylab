package dev.paylab.mockpg.kakao.error;

// 응답 형태({error_code, error_message})는 카카오페이 개발자 문서 기준.
// 코드 숫자값은 -780(승인 실패) 외에는 목 임시값이며, 실 개발자센터 대조 전까지 근사다.
public enum KakaoErrorCode {
    UNAUTHORIZED(-401, 401, "유효하지 않은 시크릿 키입니다."),
    INVALID_REQUEST(-2, 400, "잘못된 요청입니다."),
    NOT_FOUND_TID(-781, 400, "존재하지 않는 결제 건입니다."),
    APPROVAL_FAILURE(-780, 400, "approval failure!"),
    CANCEL_AMOUNT_EXCEEDED(-782, 400, "취소 가능 금액을 초과했습니다.");

    public final int errorCode;
    public final int httpStatus;
    public final String errorMessage;

    KakaoErrorCode(int errorCode, int httpStatus, String errorMessage) {
        this.errorCode = errorCode;
        this.httpStatus = httpStatus;
        this.errorMessage = errorMessage;
    }
}
