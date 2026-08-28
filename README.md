# paylab

결제 승인부터 정산 마감까지, 돈이 흐르는 전 구간을 증명과 함께 만드는 저장소입니다.
모든 성질은 그것을 검증하는 테스트와 함께만 주장합니다. 기준 문서: 기획서 (paylab-기획서.md)

## 모듈

| 모듈 | 역할 | 상태 |
|---|---|---|
| `mock-pg` | 토스페이먼츠 API 규격의 목 서버 + 웹훅 + 장애 주입 | 개발 중 |
| `mock-pg-testcontainers` | mock-pg 를 한 줄로 띄우는 Testcontainers 모듈 | 개발 중 |
| `payment-core` | 키만 꽂으면 되는 연동 스타터 + 동시성·원자성 내장 | 예정 |
| `ledger-lab` | 원장 · 일마감 배치 · 대사 (레퍼런스 구현) | 예정 |

## 이 코드가 증명하는 것들

- [x] A1(일부) 승인·취소·조회가 토스 API 형태를 따른다 — `TossPaymentApiTest`
  - 아직 문서 기반 근사이며, 실 샌드박스 응답과의 전수 대조 전까지 A1 완료로 치지 않는다
  - 이미 취소된 결제의 재취소는 `NOT_CANCELABLE_PAYMENT`, 한도 초과는 `NOT_CANCELABLE_AMOUNT`
- [x] 목이 받아들일 키 접두어를 환경변수로 조일 수 있다 — `ConfigurableKeyPrefixTest`
  - 실키가 목으로 흘러드는 것을 배포 환경마다 다르게 막기 위한 것이다
- [x] 같은 paymentKey 동시 승인 32건 중 정확히 1건만 성공한다 — `TossPaymentServiceConcurrencyTest`
- [x] 잔액 10,000원에 동시 취소 6,000원 2건 중 1건만 성공한다 — `TossPaymentServiceConcurrencyTest`
- [x] 동시 부분취소 100건의 합계가 원금을 넘지 않는다 — `TossPaymentServiceConcurrencyTest`
- [x] 카카오페이 ready→approve 2단계 흐름과 재승인 거절 — `KakaoPayApiTest`
- [x] 카카오페이 응답이 공식 규격과 같다: snake_case · 금액 6키 객체 · 승인에는 status 없음 ·
      조회 최상위에 aid 없음(payment_action_details 안) — `KakaoPayApiTest`
  - 날짜는 오프셋·밀리초 없는 `2023-07-15T21:18:22` 형식으로 고정 — `KakaoDateTimeTest`
- [x] 카카오 취소의 금액 구성은 원 결제 구성의 부분집합이다 (과세·비과세·부가세 각각 한도 검증) — `KakaoPayApiTest`
  - 잘게 쪼개 전액 취소해도 취소 누계가 원 결제 금액·부가세와 정확히 일치한다
- [x] 같은 tid 동시 승인 20건 중 1건만, 동시 부분취소 합계가 원금을 넘지 않는다 — `KakaoPaymentServiceConcurrencyTest`
  - 카카오페이에는 **서버투서버 웹훅 규격이 없다** (문서 전수 조사, kakao/GUIDE.md).
    `approval_url` 은 사용자 브라우저 리다이렉트지 웹훅이 아니다
- [x] A2 웹훅을 시나리오대로 쏠 수 있다: 정상·중복·역순·N초 지연·유실 — `TossWebhookTest`
  - `PAYMENT_STATUS_CHANGED` + 전송 헤더 3종. 페이로드는 문서 기반 근사 (toss/GUIDE.md 참조)
  - 역순은 같은 paymentKey 의 두 이벤트를 뒤집는다. 이벤트가 하나뿐인 결제는 발송되지 않는다
  - 헤더는 존재와 이름까지만 증명한다 — 값 포맷은 A1 샌드박스 대조 대상
- [x] A3 장애를 주입할 수 있다: 응답 지연 · 5xx · 타임아웃 후 성공(응답 유실) — `TossFaultInjectionTest`
  - 응답 유실은 지연 > 클라이언트 타임아웃으로 재현. 실제 포트 + 실제 HTTP 클라이언트로 검증
  - 응답 본문이 8KB(톰캣 출력 버퍼)를 넘어도 지연이 유지된다 — 첫 바이트 도착 시각으로 증명
  - 장애 주입 중에도 라이브 키 거절은 살아 있다 (필터 순서 고정)
- [x] 멱등키(`Idempotency-Key`)로 재시도해도 이중 결제가 없다 — `TossIdempotencyTest`
  - 같은 키 재전송은 최초 응답 재생, 처리 중 재요청은 409, 300자 초과는 400, GET 은 무시
  - 스코프는 멱등키+API키+주소+메서드 4-튜플 — 승인과 취소는 같은 키를 써도 충돌하지 않는다
- [x] 타임아웃으로 응답을 못 받아도 같은 키로 재시도하면 결제는 한 번뿐이다
      — `TossIdempotencyConcurrentTest` (A3 응답 유실 위에서 실제 포트로 증명)
- [x] 멱등 처리가 예외로 끝나도 그 키가 영구히 막히지 않는다 — `TossIdempotencyFilterTest`
  - 유효기간(15일) 안이면 재생하고, 지나면 새로 처리한다
- [x] 저장소는 상한을 넘으면 오래된 것부터 버려 상시 구동에도 메모리가 늘지 않는다 — `BoundedStoreTest`
- [x] 목 결제창이 paymentKey·pg_token 을 발급해 흐름이 끊기지 않는다
      — `TossCheckoutTest` · `KakaoCheckoutTest`
  - 토스: `successUrl?orderId&paymentKey&amount`, 사용자 취소는 `orderId` 없이 `PAY_PROCESS_CANCELED`
  - 카카오: `next_redirect_*` 가 실제로 열리고, 결제하면 `approval_url` 로 `pg_token` 을 붙여 보낸다
  - 주문명에 HTML 이 섞여도 화면이 깨지지 않는다
- [x] 데모 상점에서 상품→PG선택→결제창→승인까지 전 구간이 이어진다 — `DemoShopTest`
  - 토스는 결제창의 paymentKey 로 confirm, 카카오는 ready→결제창→pg_token→approve 2단계
  - 카카오 결제창은 `pg_token` 만 돌려주므로 가맹점이 주문번호로 `tid` 를 기억한다(실물과 같다)
- [x] 재고 10개에 동시 구매 100건이면 정확히 10건만 팔린다 — `DemoShopLoadTest`
  - 수량을 1~3개로 섞어도 판매 합계가 재고를 넘지 않는다
  - 서로 다른 상품은 서로의 재고에 영향을 주지 않는다
  - 결제가 실패·취소되면 잡아둔 재고가 돌아온다
- [x] 재고 복구는 정확히 한 번만 일어난다 — `StockReleaseTest`
  - 실패 페이지를 여러 번 열거나 동시에 열어도 재고가 부풀지 않는다
  - 결제가 성공한 주문의 재고는 되살아나지 않는다 (같은 물건을 두 번 팔지 않는다)
- [x] 재고는 남은 수량보다 많이 나가지 않는다 (동시 200건) — `ProductCatalogTest`
- [x] 부하 결과가 오류를 성공·거절에 섞지 않는다 — `LoadRunnerTest`
- [x] 부하 규모를 정해 돌리면 화면의 판정이 실제 재고와 일치한다 — `LoadTestControllerTest`
- [x] 흐름 로그가 인증 키 값을 남기지 않는다 (방식만 남긴다) — `FlowLogFilterTest`
- [x] 로그 버퍼는 상한을 지키고, 화면 하나가 끊겨도 다른 화면은 계속 받는다 — `LogBufferTest`
- [x] A4 Testcontainers 모듈로 한 줄에 뜬다 — `MockPgContainerTest`
  - `new MockPgContainer()` 가 부트 jar 에서 이미지를 즉석 빌드해 기동. 레지스트리 불필요

## 구조 규약

PG사 단위 패키지 아래 MVC 레이어를 둔다. 새 결제사는 같은 모양의 패키지를 추가한다.

```
mock-pg/src/main/java/dev/paylab/mockpg/
├─ common/            # PG 공통 (Clock · KeyedLock · BoundedStore · 흐름 로그).
│                     # 에러 포맷은 PG마다 달라 공통에 두지 않는다
├─ demo/              # 가맹점 역할 (상점 · 재고 · 부하 테스트). PG 가 아니라 레이어 규약 예외 —
│                     # payment-core 가 생기면 그쪽 사용 예제로 옮긴다
├─ toss/              # 단건 승인형: confirm → done
│  ├─ controller/     # 엔드포인트 + 예외 → 규격 에러 응답
│  ├─ service/        # 승인·취소 규칙
│  ├─ repository/     # 저장·조회 (직렬화는 service 가 KeyedLock 으로)
│  ├─ domain/  dto/   # Payment 모델 · 요청 레코드
│  └─ security/       # Basic base64("sk_test_...:")
└─ kakao/             # 2단계 승인형: ready → (사용자 승인) → approve
   └─ (toss 와 같은 레이어 구성 · Authorization: SECRET_KEY 방식)
```

엔드포인트 경로는 실제 PG와 동일하게 유지한다. 목을 쓰는 쪽은 base URL 만 바꾸면 된다.
경로가 겹치는 PG가 들어오면 그때 프로파일별 포트 분리로 푼다.

## 실행

```bash
./gradlew test                # 전체 테스트 (Testcontainers 는 Docker 필요)
./gradlew :mock-pg:test       # mock-pg 테스트만
./gradlew :mock-pg:bootRun    # 목 서버 (:8090)
```

테스트에서 컨테이너로 쓰려면 (Testcontainers):

```java
try (var mockPg = new MockPgContainer()) {
    mockPg.start();                       // 부트 jar 에서 이미지 즉석 빌드
    var baseUrl = mockPg.baseUrl();       // http://host:mappedPort
}
```

인증은 각 PG 방식 그대로입니다 (토스: Basic 시크릿, 카카오: `SECRET_KEY {key}`). 목 서버는 테스트·개발 키 형식만 받습니다.

## 데모 상점 (브라우저로 전 구간 확인)

서버를 띄우고 `http://localhost:8090/mock/demo` 를 열면 실제 결제 흐름을 눌러볼 수 있습니다.

```
상품 상세 → 바로 구매 → PG 선택(토스 / 카카오) → 결제창 → 승인 결과
```

가맹점 역할이라 PG 를 직접 부르지 않고 **HTTP 로 API 를 호출**합니다 — 인증 필터와 규격을
그대로 통과하는 경로여야 데모가 의미가 있습니다. payment-core 가 생기면 그쪽 사용 예제로 옮깁니다.

상품마다 **재고**가 있고, 재고는 결제 전에 잡았다가 결제가 실패·취소되면 되돌립니다.

### 부하 테스트 (규모를 직접 정해서)

`http://localhost:8090/mock/demo/load` 에서 **상품 · 재고 · 동시 사용자 수 · 1인당 수량**을
정해 돌릴 수 있습니다. 주문부터 결제 승인까지 전 구간을 태우므로 상점의 재고 처리와
PG 의 승인 원자성이 함께 검증됩니다.

예: 재고 10 · 동시 사용자 100 →

```
이중 판매 없음 — 재고 한도 안에서만 팔렸습니다
  재고 → 판매 → 남음      10 → 10 → 0
  구매 성공 / 재고부족 거절   10 / 90
  소요 161ms · 처리량 621건/초 · 지연 p50 83ms / p95 135ms / 최대 159ms
```

동시 사용자는 최대 500명입니다 — 목이 자기 자신을 때리는 구조라 상한을 둡니다.
지연·처리량은 참고값이며 머신마다 다릅니다(테스트는 이 숫자를 단언하지 않습니다).

### 서버 로그를 같은 화면에서

데모·부하·결제창 **모든 화면 아래에 로그 콘솔이 붙어 있습니다.** 버튼을 누르는 동안
무슨 요청이 오가고 어떤 판단이 내려지는지 페이지를 떠나지 않고 볼 수 있습니다.
접기·지우기가 되고, 크게 보려면 `/mock/demo/logs` 를 새 창으로 엽니다.

터미널에도 같은 내용이 찍힙니다:

```
[shop ] POST /mock/demo/pay/toss → 303 (2ms)
[mock ] POST /mock/toss/checkout/success → 303 (2ms)
[toss ]   승인 paymentKey=9eLhsTUA… orderId=order_a3119fbeca97 amount=29900 → DONE
[toss ] POST /v1/payments/confirm → 200 (16ms) auth=Basic ****
[idem ]   같은 멱등키 → 최초 응답 재생 (실제 처리 안 함, 200 재생)
[fault]   장애 주입: 처리 없이 500 으로 거절
```

**인증 헤더는 방식만 남기고 키 값은 남기지 않습니다** — 로그가 실키 유출 경로가 되면 안 되기
때문이고, 그 성질에 테스트가 붙어 있습니다. 조용히 쓰려면 `LOG_LEVEL_FLOW=WARN`.

## 결제창 (브라우저로 확인)

실제 흐름에서 `paymentKey`·`pg_token` 은 결제창이 발급합니다. 목에도 가짜 결제창이 있어
브라우저로 눌러가며 확인할 수 있습니다. 실물 디자인을 베끼지 않고 화면에 MOCK 임을 밝힙니다.

```
http://localhost:8090/mock/toss/checkout?orderId=order_demo01&amount=15000
  &orderName=무선이어폰&successUrl=https://내상점/success&failUrl=https://내상점/fail
```

버튼은 결제하기 · 결제 취소 · 카드사 승인 거절 셋이고, 누르면 규격대로 가맹점 주소로 돌아갑니다.
카카오는 `ready` 응답의 `next_redirect_pc_url` 을 그대로 열면 됩니다.

## 배포

컨테이너로 상시 구동할 수 있습니다. 설정은 전부 환경변수이며 목록은 `deploy/.env.example` 입니다.

```bash
docker build --platform linux/amd64 -f mock-pg/Dockerfile -t paylab/mock-pg .
cd deploy && cp .env.example .env   # 값을 채운 뒤
docker compose up -d
./switch.sh <새 이미지 태그>          # 블루-그린 전환
```

`switch.sh` 는 새 색을 띄우고 **헬스가 통과한 뒤에만** 트래픽을 옮깁니다. 실패하면 옮기지 않으므로
기존 색이 계속 서비스하고, 이전 색은 롤백용으로 남습니다.
저장소는 용량 상한(`STORE_CAPACITY`)이 있어 상시 구동해도 메모리가 무한히 늘지 않습니다.

## 키 정책

**실키는 어떤 형태로도 저장소에 넣지 않습니다.** 코드·테스트에 있는 `sk_test_paylab`,
`DEV_paylab_mock_key` 는 실재하지 않는 허구 문자열입니다. 실 샌드박스 대조 테스트(A1)가
실키를 필요로 하게 되면 환경 변수로만 주입하며, `.env`·로컬 설정 파일은 gitignore 대상입니다.

## 원칙

파일·설계 원칙은 기획서의 불변 원칙을 따릅니다. 요약: PG는 토스페이먼츠 하나만 깊게,
래퍼가 아니라 증명이 본체, 회사 도메인 재현 금지, 어드민 없음.

UI 는 원래 만들지 않는 것이 원칙이었으나 **결제창과 데모 상점만 예외**로 두었습니다
(2026-08-28 개정). 실제 흐름에서 `paymentKey`·`pg_token` 은 결제창이 발급하는데
그것이 없으면 호출자가 값을 지어내야 해서, UI 부재가 곧 프로토콜 공백이었기 때문입니다.
실물 디자인은 베끼지 않고 화면에 MOCK 임을 밝히며, 관리 화면·어드민은 여전히 만들지 않습니다.
