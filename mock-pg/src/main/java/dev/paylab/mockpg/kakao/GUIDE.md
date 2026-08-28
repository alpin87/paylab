# 카카오페이 규격 가이드 (목 구현 근거)

이 패키지가 재현하는 실제 카카오페이 온라인 단건 결제 규격. 공식 문서에서 직접 확인한 것은 [확인],
2차 출처·추론은 [추정]으로 구분한다. 목과 규격이 다른 지점은 "목과의 차이"에 모은다.

## 흐름 [확인]

`ready → (사용자 결제수단 선택·인증) → approve` 2단계. Host `open-api.kakaopay.com`,
전 API `POST` + `application/json`. 테스트 CID `TC0ONETIME`.
플랫폼 타임아웃 11초. 식별자 길이: CID 10자, TID 20자, AID 20자, SID 20자.

## 인증 [확인]

- `Authorization: SECRET_KEY {키}` — scheme 과 키 사이 공백 필수.
- 테스트 환경은 `DEV_SECRET_KEY` 와 `SECRET_KEY` 둘 다 허용.
- 키 값이 `DEV` 로 시작한다는 규정은 공식 문서에 없음 [추정 — 커뮤니티 예제 관측뿐].

## 날짜 포맷 [확인]

전 응답의 `created_at`·`approved_at`·`canceled_at` 은 `"2023-07-15T21:18:22"` —
**오프셋 없음, 밀리초 없음, Z 없음.** 타임존 명시는 문서 어디에도 없다(KST 는 [추정]).

> 함정: Jackson 기본 `LocalDateTime` 직렬화는 **초가 0이면 초를 생략**해 `2023-07-15T21:18` 로 나간다.
> 포매터를 명시적으로 고정해야 규격과 같아진다.

## 응답 스키마 [확인 — 공식 예시 JSON 기준]

필드명은 전부 snake_case.

### ready — 필드 5개뿐. `aid`·`sid`·`status` 없음

`tid`, `next_redirect_app_url`, `next_redirect_mobile_url`, `next_redirect_pc_url`, `created_at`

### approve — **`status` 없음**

`aid`, `tid`, `cid`, `sid`(정기결제 CID 로 요청했을 때만), `partner_order_id`, `partner_user_id`,
`payment_method_type`(CARD|MONEY), `amount`, `card_info`(카드일 때만), `item_name`, `item_code`,
`quantity`, `created_at`, `approved_at`, `payload`

### cancel — `status` 있음. 금액 객체 4종

`aid`, `tid`, `cid`, `status`, `partner_order_id`, `partner_user_id`, `payment_method_type`,
`amount`(원 결제), `approved_cancel_amount`(이번 취소분), `canceled_amount`(누계),
`cancel_available_amount`(잔여), `item_name`, `item_code`, `quantity`,
`created_at`, `approved_at`, `canceled_at`, `payload`

### order — 최상위 `aid` 없음(`payment_action_details[]` 안에만). `approved_cancel_amount` 없음

`tid`, `cid`, `status`, `partner_order_id`, `partner_user_id`, `payment_method_type`,
`amount`, `canceled_amount`, `cancel_available_amount`, `selected_card_info`,
`item_name`, `quantity`, `created_at`, `approved_at`, `payment_action_details[]`

`payment_action_details[]` 원소: `aid`, `payment_action_type`(PAYMENT|CANCEL|ISSUED_SID),
`payment_method_type`, `amount`(Integer), `point_amount`, `discount_amount`, `green_deposit`,
`approved_at`, `payload`

### 금액 객체 [확인]

`amount`·`approved_cancel_amount`·`canceled_amount`·`cancel_available_amount` **모두 하위 키가 동일**:
`total`, `tax_free`, `vat`, `point`, `discount`, `green_deposit`

`vat` 미전송 시 자동계산 = `(total − tax_free) / 11` 반올림.
취소도 동일: `cancel_vat_amount` 미전송 시 `(cancel_amount − cancel_tax_free_amount) / 11` 반올림.

`cancel_tax_free_amount` 는 **필수**다(규격 O).

### 취소 금액 구성의 불변식 (목의 규칙)

**취소의 금액 구성은 원 결제 구성의 부분집합이어야 한다.** 목은 취소마다 비과세분과 과세분을
각각 잔여 한도와 대조하고, 넘으면 -781 로 거절한다. 총액만 검사하면 아래가 통과해 버린다:

- 총액 10000(비과세 2000, 과세 8000)에서 과세분만 5000+4000 취소 →
  잔여가 `{total: 1000, tax_free: 2000}` 이 되어 총액보다 비과세가 크다.
- 전액을 취소했는데 `canceled_amount.tax_free` 가 원 결제의 절반이라 `amount` 와 안 맞는다.

이 불변식 덕분에 잔여 금액은 단순 뺄셈으로 계산해도 항상 설명 가능한 값이 된다.

부가세는 예외를 하나 둔다. 자동계산 `(취소금액 − 취소비과세)/11` 은 반올림 때문에 잔여를
1원 넘길 수 있어(11000원을 5500씩 나누면 455+455=910 > 909), **자동계산 값은 잔여에 맞춰 낮춘다.**
목의 편의 계산이 정상 요청을 거절하게 두지 않기 위해서다. 반면 `cancel_vat_amount` 를
직접 보내면 그건 요청자의 주장이므로 잔여를 넘으면 거절한다.

### 카드 정보 — 승인과 조회의 객체 이름·키가 다르다 [확인]

- approve 의 `card_info`: 12키, **전부 String** (`bin`, `card_type`, `install_month`("00"),
  `approved_id`, `card_mid`, `interest_free_install`, `installment_type`, `card_item_code`,
  `kakaopay_purchase_corp`(+`_code`), `kakaopay_issuer_corp`(+`_code`))
- order 의 `selected_card_info`: 5키 (`card_bin`, `install_month`(**Integer**),
  `installment_type`, `card_corp_name`, `interest_free_install`)

## 상태 값 [확인 — 13개]

`READY`, `SEND_TMS`, `OPEN_PAYMENT`, `SELECT_METHOD`, `ARS_WAITING`, `AUTH_PASSWORD`, `ISSUED_SID`,
`SUCCESS_PAYMENT`, `PART_CANCEL_PAYMENT`, `CANCEL_PAYMENT`, `FAIL_AUTH_PASSWORD`, `QUIT_PAYMENT`,
`FAIL_PAYMENT`.
승인 완료는 `APPROVED` 가 아니라 **`SUCCESS_PAYMENT`**. 부분취소 잔여는 `PART_CANCEL_PAYMENT`,
누적 취소가 전액에 도달하면 `CANCEL_PAYMENT`.

목이 실제로 도달하는 상태는 이 중 4개(`READY`, `SUCCESS_PAYMENT`, `PART_CANCEL_PAYMENT`,
`CANCEL_PAYMENT`)뿐이다. 나머지 9개는 결제창·ARS·비밀번호 인증 등 목의 범위 밖 단계의 상태다.

## 승인 시 금액 검증 [확인]

approve 요청의 `total_amount` 는 선택이지만 **보내면 ready 때의 금액과 일치해야 한다.**
목은 불일치를 승인 실패(-780)로 거절한다 — 없는 tid·재승인·주문번호 불일치와 같은 코드다.

## 에러 응답 [확인]

`{"error_code": 음수 Integer, "error_message": "...", "extras"?: {method_result_code, method_result_message}}`

- 공통: -400, -401(SECRET KEY 오류), -403, -404, -429, -500, -503
- 결제: -731 "invalid cid!", -780 "approval failure!", -781 "cancel failure!" (전부 HTTP 400)
- -780 을 "재승인 시도" 코드로 쓰는 것은 [추정] — 문서상 -780 은 원천사 승인 실패의 일반 코드다.
  전체 오류코드표는 "결제 오류코드 다운로드(v1.7)" 별도 파일로만 제공되어 미확보.

## 웹훅은 존재하지 않는다 [확인 — 전수 조사]

**카카오페이 온라인 결제에는 가맹점 서버로 보내는 서버투서버 알림 규격이 없다.**
개발자센터 문서 28개를 전수 열거해 확보한 25개 본문에서
`웹훅`/`webhook`/`콜백`/`callback`/`통보`/`재전송`/`서명`/`signature` 는 **0건**이다.
ready 요청 20개 필드 어디에도 알림 수신 URL 을 등록할 자리가 없다 — 켤 방법 자체가 API 에 없다.

결제 결과를 아는 경로는 둘뿐이고 둘 다 가맹점이 능동적으로 움직인다:
① `/approve` 의 동기 응답, ② `/order` 폴링.

`approval_url`·`cancel_url`·`fail_url` 은 **웹훅이 아니라 사용자 브라우저 리다이렉트**다.
문서 원문: "결제 대기 화면은 ... 결제 상태를 지속적으로 직접 체크(polling 방식)합니다.
사용자가 ... 인증까지 마치면, **결제 대기 화면이** approval_url 로 redirect 합니다."
`pg_token` 은 쿼리스트링으로 사용자 브라우저를 거쳐 가맹점에 도달한다.
요청 유효시간 15분 경과 시 `fail_url` 로 리다이렉트.

검색으로 나오는 "카카오페이 웹훅"은 전부 다른 주체다 — PortOne 의 `noticeUrls`,
Adyen·Nuvei 등 글로벌 PSP 의 자체 통지, developers.kakao.com 의 소셜 플랫폼 웹훅
(연결끊기·계정상태·메시지전송·채널 — 결제 이벤트 없음). 이걸 근거로 만들면 목이 아니라 창작이다.

따라서 이 패키지에 웹훅이 없는 것은 스코프 판단이 아니라 **규격에 없기 때문**이다.

## 문서 자체의 오류 (원문 그대로) [확인]

목 구현은 아래를 문서 표·논리에 맞춰 해석했다.

1. 취소 응답 **표에는 `aid` 가 있는데 샘플 JSON 에는 없다** → 표를 따라 포함. `aid` 설명이
   "승인/취소가 구분된 결제번호"이므로 취소마다 새 aid 발급이 맞다 [추정].
2. 취소 샘플 JSON 에 `"amount"` 키가 **두 번** 나온다 — 오타 [추정].
3. 취소 요청 curl 샘플에 트레일링 콤마가 있어 유효한 JSON 이 아니다.
4. 조회 샘플의 `cancel_available_amount.total` 이 0인데 `canceled_amount` 도 0이고 상태는
   `SUCCESS_PAYMENT` — 모순. 목은 `cancel_available_amount = amount − canceled_amount` 로 계산 [추정].
5. 조회 샘플의 `payment_action_details[]` 에 `payment_method_type` 이 있는데 필드 표에는 없다 — 표 누락 [추정].
6. ready 요청 샘플이 `quantity`·`total_amount` 를 문자열로 보낸다(표는 Integer). 실서버가 관대하게
   받는다는 뜻 [추정] — Jackson 기본 설정이 강제 변환하므로 목에서 별도 조치 불필요.

## 목과의 차이 (알고 유지 중인 것)

- **`SECRET_KEY` 값이 `DEV` 로 시작해야 한다는 것은 목 고유 제약이다.** 공식 문서에 그런 규정이
  없으므로(위 인증 절의 [추정]), 실 카카오 키 포맷으로 설정된 클라이언트는 목에서 401 이 된다.
  실키가 목으로 흘러드는 사고를 막으려는 의도적 제약이다.
- `approval_url`·`cancel_url`·`fail_url` 은 규격상 필수이며 목도 필수로 검증한다
  (없거나 http(s) 가 아니면 -400). 앞의 둘은 결제창이 실제로 사용하고, `fail_url` 은 아직 쓰지 않는다.
- `next_redirect_*` 세 주소가 실물은 `mockup-pg-web.kakao.com` 을 가리키지만, 목은
  **목 자신의 결제창**(`/mock/kakao/checkout/{tid}`)을 가리킨다. 그러지 않으면 흐름이 끊긴다.
  앱·모바일·PC 세 주소가 같은 화면인 것도 목의 단순화다.
- 사용자 인증 단계(결제창·리다이렉트·pg_token 발급)는 목의 범위 밖 — `pg_token` 은 존재만 검사한다.
- `sid`(정기결제), `payload`, `item_code`, `available_cards`, `install_month` 등 선택 필드와
  정기결제·부가기능 API 는 미구현. 단건 결제 흐름만 다룬다.
- `card_info`/`selected_card_info` 는 `payment_method_type` 이 CARD 일 때만 내려주며 값은 고정 예시다.
  규격은 `card_info` 를 12키로 적지만 목은 **11키**를 내보낸다 — 값이 없는 `card_item_code` 를
  null 로 싣는 대신 키째 뺐다(공식 예시도 이 키를 싣지 않는다). 값을 지어내지 않기 위한 선택이다.
- 부가세는 `0 ≤ vat ≤ 총액`, 취소 시 `0 ≤ 취소부가세 ≤ 이번 취소 과세분`이자 잔여 이하라는
  제약을 목이 추가로 건다. 규격에 명시된 제약은 아니지만, 없으면 "취소 100원에 부가세 909원"
  같은 값이 통과해 하위키가 총액을 넘는다.
- -780 외 error_code 숫자값은 목 임시값.

## 참고 문서

- 단건 결제: https://developers.kakaopay.com/docs/payment/online/single-payment
- 결제 취소: https://developers.kakaopay.com/docs/payment/online/cancellation
- 주문 조회: https://developers.kakaopay.com/docs/payment/online/payment-detail
- 이해하기: https://developers.kakaopay.com/docs/payment/online/common
- 참고하기(타임아웃·에러 샘플): https://developers.kakaopay.com/docs/payment/online/reference
- 인증: https://developers.kakaopay.com/docs/getting-started/api-common-guide/authentication
- 공통 에러: https://developers.kakaopay.com/docs/getting-started/api-common-guide/error-code

(조사일: 2026-08-27 / 웹훅 부재·응답 스키마 전수 조사 2026-08-28)
