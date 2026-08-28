package dev.paylab.mockpg.kakao.error;

// 응답 형태({error_code, error_message})와 코드·메시지는 카카오페이 개발자 문서 기준 (kakao/GUIDE.md).
// -400·-401·-780·-781 과 그 메시지는 공식 문서에서 확인한 값이다.
// 실패 코드는 경로별로 다르다: 승인 실패는 -780, 취소 실패는 -781.
// 없는 tid 로 취소하는 경우가 -781 인 근거는 공식 취소 실패 샘플의
// extras.method_result_message 가 "원거래없음"이라는 것이다.
// 조회(order)의 실패 코드는 문서에 없어 목 임시값을 쓴다.
public enum KakaoErrorCode {
    UNAUTHORIZED(-401, 401, "권한이 없습니다."),
    INVALID_REQUEST(-400, 400, "잘못된 요청입니다."),
    INVALID_CID(-731, 400, "invalid cid!"),
    APPROVAL_FAILURE(-780, 400, "approval failure!"),
    CANCEL_FAILURE(-781, 400, "cancel failure!"),
    NOT_FOUND_TID(-782, 400, "존재하지 않는 결제 건입니다.");

    public final int errorCode;
    public final int httpStatus;
    public final String errorMessage;

    KakaoErrorCode(int errorCode, int httpStatus, String errorMessage) {
        this.errorCode = errorCode;
        this.httpStatus = httpStatus;
        this.errorMessage = errorMessage;
    }
}
