# 토스페이먼츠 규격 가이드 (목 구현 근거)

이 패키지가 재현하는 실제 토스페이먼츠 API 규격 요약. 공식 문서에서 직접 확인한 것은 [확인],
2차 출처·관례 기반은 [추정]으로 표시한다. 목 구현과 규격이 다른 지점은 맨 아래 "목과의 차이"에 모은다.

## 인증 [확인]

- `Authorization: Basic base64("{시크릿키}:")` — 시크릿 키 뒤에 `:`를 붙여 인코딩.
- 콜론 누락 시 403 `INCORRECT_BASIC_AUTH_FORMAT`, 잘못된 키는 401 `UNAUTHORIZED_KEY`.
- 실제 키 형식: 테스트 `test_sk_...`, 라이브 `live_sk_...`.

## 코어 API [확인]

| 엔드포인트 | 요청 | 응답 |
|---|---|---|
| `POST /v1/payments/confirm` | `paymentKey`(≤200자)·`orderId`(6~64자)·`amount` 모두 필수 | Payment |
| `POST /v1/payments/{paymentKey}/cancel` | `cancelReason` 필수(≤200자), `cancelAmount` 생략 시 전액 취소 | Payment (`cancels` 누적) |
| `GET /v1/payments/{paymentKey}` | - | Payment |
| `GET /v1/payments/orders/{orderId}` | - | Payment |

### 주요 에러 코드 [확인]

| API | HTTP | 코드 |
|---|---|---|
| confirm | 400 | `ALREADY_PROCESSED_PAYMENT`, `INVALID_REQUEST`, `BELOW_MINIMUM_AMOUNT` |
| confirm | 403 | `REJECT_CARD_PAYMENT` |
| confirm | 500 | `FAILED_PAYMENT_INTERNAL_SYSTEM_PROCESSING` |
| cancel | 400 | `ALREADY_CANCELED_PAYMENT` "이미 취소된 결제 입니다." |
| cancel | 403 | `NOT_CANCELABLE_PAYMENT` "취소 할 수 없는 결제 입니다." |
| cancel | 403 | `NOT_CANCELABLE_AMOUNT` "취소 할 수 없는 금액 입니다." |
| cancel | 403 | `EXCEED_CANCEL_LIMIT`, `FORBIDDEN_CONSECUTIVE_REQUEST` 등 |
| cancel | 400 | `NOT_MATCHES_REFUNDABLE_AMOUNT`, 환불계좌 관련 다수 |
| 조회·cancel | 404 | `NOT_FOUND_PAYMENT` |
| 공통 | 401 | `UNAUTHORIZED_KEY` |
| 공통 | 403 | `INCORRECT_BASIC_AUTH_FORMAT` |

취소 경로의 전체 코드는 30건이다(위는 목이 쓰거나 인접한 것만). 에러 바디는
`{"code": "...", "message": "..."}` [추정 — 바디 스키마 원문은 미인용, 관례상 확실시].

### 취소 실패 코드의 발생 조건 [확인 — FAQ 원문]

- `NOT_CANCELABLE_AMOUNT`: "취소를 요청한 금액이 승인된 금액보다 크면" 발생.
  취소 면세금액이 기존 면세금액보다 큰 경우도 같은 코드.
- `NOT_CANCELABLE_PAYMENT`: "API 키값이 잘못되었거나, **이미 취소된 결제**이면" 발생.

**금액 초과와 한도 초과는 다른 코드다.** `EXCEED_CANCEL_LIMIT`(403, "취소 한도 금액을 초과
하였습니다.")는 `NOT_CANCELABLE_AMOUNT` 와 별개이며 발생 조건 서술이 문서에 없다 [미확인].
목은 조건이 서술된 `NOT_CANCELABLE_AMOUNT` 만 쓰고 한도 개념은 구현하지 않는다.

### 문서가 상충하는 지점 (목의 선택)

이미 전액 취소된 결제를 다시 취소할 때 무엇이 내려오는지 문서가 갈린다 —
FAQ 는 `NOT_CANCELABLE_PAYMENT`(403)라고 조건까지 서술하는데, 에러 표에는
`ALREADY_CANCELED_PAYMENT`(400)도 취소 경로에 별도로 있다. **목은 발생 조건이 서술된
FAQ 쪽(`NOT_CANCELABLE_PAYMENT`)을 따른다.** 실 샌드박스 호출 없이는 확정 불가 —
A1 잔여 대조 항목이다.

또 하나 [미확인]: FAQ 가 말하는 기준은 "승인된 금액"이지 부분취소 후 잔액(`balanceAmount`)이
아니다. 부분취소를 거쳐 잔액만 초과한 경우에도 `NOT_CANCELABLE_AMOUNT` 인지는 확인되지 않았다.
목은 잔액 기준으로 이 코드를 쓴다.

## 멱등키 [확인]

**헤더는 `Idempotency-Key`.** 규격은 "인증 및 기타 헤더 설정" 페이지에만 문서화돼 있고,
에러 코드 레퍼런스에는 멱등 에러가 **한 건도 실려 있지 않다**(전체 에러 표를 받아 검색해 0건).

- 적용 대상: **모든 POST API** (승인·취소 포함). **GET 은 헤더를 무시한다** — 에러가 아니다.
- 스코프는 **멱등키 + API 키 + API 주소 + HTTP 메서드** 4-튜플. **요청 본문은 포함되지 않는다.**
  따라서 주소·메서드가 다르면 같은 멱등키를 써도 충돌하지 않는다.
- 같은 요청이 다시 오면 "실제로 요청이 이루어지지 않고 첫 번째 요청 응답과 같은 응답"이 온다.
- 키 제약: 최대 300자, 선택 헤더, UUID 같은 무작위 고유값 권장.
- TTL: **처음 요청한 날부터 15일.**
- 에러는 이 둘뿐이다:

| HTTP | 코드 | 메시지 | 조건 |
|---|---|---|---|
| 400 | `INVALID_IDEMPOTENCY_KEY` | 멱등키는 300자 이하여야 합니다. | 길이 초과일 때만 |
| 409 | `IDEMPOTENT_REQUEST_PROCESSING` | 이전 멱등 요청이 처리중입니다. | 첫 요청이 처리 중일 때 |

- 문서 경고: "멱등한 요청에서 에러가 반환되었을 때 **멱등키를 변경해서** 재시도하는 것은 위험하다."

### 문서에 없어 목이 판단으로 정한 것 [미확인]

- **같은 멱등키에 다른 본문**을 보냈을 때의 동작이 문서 어디에도 없다. 목은 **본문을 비교하지 않고
  최초 응답을 재생**한다 — 스코프 정의에 본문이 빠져 있다는 점을 따른 판단이지 문서 근거가 아니다.
  (토스 블로그의 422 는 IETF 일반론을 설명한 튜토리얼이지 토스 API 동작이 아니므로 근거가 못 된다.)
- 실패 응답도 재생 대상인지 명시가 없다. 목은 상태 코드와 무관하게 최초 응답을 저장·재생한다.
- 재생 응답이 재생임을 알리는 헤더가 있는지, 상태 코드가 원본과 같은지 명시가 없다.
- 허용 문자셋, 빈 문자열 헤더의 동작, "API 키" 단위의 정확한 의미(키 문자열인지 상점인지)가 미문서화다.
- **409 의 해제 조건**도 문서에 없다. 목은 처리가 응답을 남기지 못하고 예외로 끝나면
  "처리 중" 표시를 지워 재시도가 가능하게 한다 — 안 그러면 그 멱등키가 TTL(15일) 내내
  409 에 갇혀 복구할 방법이 없다. 규격 근거가 아니라 목의 판단이다.

전부 실 샌드박스 대조(A1 의 남은 절반)에서 확정할 항목이다.

## Payment 객체 [확인]

- 상태 전이: `READY` → `IN_PROGRESS` → `DONE` | `ABORTED`, 가상계좌 `WAITING_FOR_DEPOSIT`,
  취소 `PARTIAL_CANCELED` | `CANCELED`, 유효시간(30분) 초과 `EXPIRED`.
- 주요 필드: `version`, `paymentKey`, `type`, `orderId`, `orderName`, `mId`, `currency`,
  `method`(nullable), `totalAmount`, `balanceAmount`(취소 가능 잔액), `status`,
  `requestedAt`, `approvedAt`(nullable), `cancels[]`.
- Cancel 객체: `cancelAmount`, `cancelReason`, `canceledAt`, `transactionKey`, `cancelStatus`(성공=`DONE`).

## 웹훅 [확인 — A2 의 규격 근거]

- HTTP POST, JSON 바디. 결제 관련 이벤트:
  - `PAYMENT_STATUS_CHANGED` — `data` = 상태가 변경된 Payment 객체
  - `CANCEL_STATUS_CHANGED` — `data` = Cancel 객체
  - `DEPOSIT_CALLBACK`(가상계좌) — 래핑 없는 평면 구조 + `secret` 검증 필드
- 페이로드 공통: `eventType`, `createdAt`(`yyyy-MM-dd'T'HH:mm:ss.SSSSSS`, 마이크로초 6자리·오프셋 없음), `data`.
- 요청 헤더: `tosspayments-webhook-transmission-id`, `tosspayments-webhook-transmission-time`,
  `tosspayments-webhook-transmission-retried-count`.
- **결제 웹훅에는 서명 헤더가 없다** (`tosspayments-webhook-signature`는 payout/seller 이벤트 전용).
  목에 HMAC 서명을 넣으면 오히려 실물과 달라진다.
- 재전송 정책: **10초 내 200 응답이 성공**. 실패 시 최대 7회, 간격은 1·4·16·64·256·1024·4096분
  (4배 지수 백오프), 최초 전송부터 3일 19시간까지. 재시도 회차는 `retried-count` 헤더로 전달.
- 주의: 2차 출처에 `data`가 `{paymentKey, status, orderId}` 3필드인 구버전 예시가 돌아다닌다.
  현행 공식 레퍼런스는 "Payment 객체" — 전체 필드 일치 여부는 실 샌드박스 대조(A1 잔여분) 대상.

## 결제창 리다이렉트 [확인]

목은 **결제창(구버전) 규격**을 재현한다 — `successUrl` 에 파라미터 3개가 붙는다:

    {successUrl}?orderId={ORDER_ID}&paymentKey={PAYMENT_KEY}&amount={AMOUNT}

주문서형·결제창형(구 결제위젯)은 여기에 `paymentType`(NORMAL|BRANDPAY)이 하나 더 붙지만,
목의 confirm 이 그 값을 쓰지 않아 단순한 쪽을 골랐다. 파라미터 **순서는 규격이 아니다** —
문서 안에서도 위젯 가이드와 SDK 레퍼런스의 순서가 서로 다르다. 이름만 규격이다.

실패는 두 제품군 공통이다:

    {failUrl}?code={ERROR_CODE}&message={ERROR_MESSAGE}&orderId={ORDER_ID}

**단, `PAY_PROCESS_CANCELED`(사용자 취소)일 때는 `orderId` 가 전달되지 않는다** — 결제 과정
자체가 중단된 것이라서다. 위젯·결제창 가이드 양쪽에 같은 문장으로 명시돼 있다.

`failUrl` 로 오는 코드는 일반 결제 기준 셋뿐이다:
`PAY_PROCESS_CANCELED`("사용자에 의해 결제가 취소되었습니다."),
`PAY_PROCESS_ABORTED`("결제 진행 중 승인에 실패하여 결제가 중단되었습니다."),
`REJECT_CARD_COMPANY`("결제 승인이 거절되었습니다."). 브랜드페이는 별도이며 목의 범위 밖이다.

식별자 규격: `paymentKey` 최대 200자(허용 문자셋은 문서에 없음 [미확인]. 문서의 예시 두 개가
모두 영숫자 48자라 목도 그렇게 생성한다), `orderId` 는 `^[A-Za-z0-9_-]{6,64}$`.

## 목과의 차이 (알고 유지 중인 것)

- 키 형식: 목은 허구 문자열 `sk_test_paylab`을 쓴다. 실제 형식(`test_sk_...`)과 접두 순서가 다르다 —
  실키 커밋 금지 원칙에 따른 의도적 허구. 형식까지 맞출지는 별도 결정.
- confirm 이 `READY`/`IN_PROGRESS` 단계 없이 곧장 `DONE`을 만든다 — 결제창 인증 단계는 목의 범위 밖.
- 웹훅 전송 헤더는 이름·존재만 목이 보장한다. `transmission-time` 은 오프셋이 붙은 형식을 쓰는데
  실물의 값 포맷은 문서에 없어 미확인 — A1 샌드박스 대조에서 확정할 항목.
- 중복 시나리오의 재전송은 실물 동작이 아니다. 실물은 200 을 받으면 재전송하지 않는다 —
  목은 수신측이 중복을 겪는 상황을 강제로 만들고, 형태(같은 transmission-id·retried-count 증가)만 따른다.
- `/mock/*` 컨트롤 엔드포인트는 인증이 없다. 로컬·CI 안에서만 띄우는 것을 전제로 한 결정이며,
  포트에 닿는 누구나 웹훅 대상 URL 을 바꿀 수 있다.
- `BELOW_MINIMUM_AMOUNT`, `EXPIRED`, 가상계좌는 미구현.

## 참고 문서

- 코어 API: https://docs.tosspayments.com/reference
- 에러 코드: https://docs.tosspayments.com/reference/error-codes
- 인증: https://docs.tosspayments.com/reference/using-api/authorization
- 웹훅 가이드(재전송 정책): https://docs.tosspayments.com/guides/v2/webhook
- 웹훅 이벤트 레퍼런스(페이로드·헤더): https://docs.tosspayments.com/reference/using-api/webhook-events

(조사일: 2026-08-27)
