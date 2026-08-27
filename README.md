# paylab

결제 승인부터 정산 마감까지, 돈이 흐르는 전 구간을 증명과 함께 만드는 저장소입니다.
모든 성질은 그것을 검증하는 테스트와 함께만 주장합니다. 기준 문서: 기획서 (paylab-기획서.md)

## 모듈

| 모듈 | 역할 | 상태 |
|---|---|---|
| `mock-pg` | 토스페이먼츠 API 규격의 목 서버 + 장애 주입 | 개발 중 |
| `payment-core` | 키만 꽂으면 되는 연동 스타터 + 동시성·원자성 내장 | 예정 |
| `ledger-lab` | 원장 · 일마감 배치 · 대사 (레퍼런스 구현) | 예정 |

## 이 코드가 증명하는 것들

- [x] A1(일부) 승인·취소·조회가 토스 API 형태를 따른다 — `PaymentApiTest`
  - 아직 문서 기반 근사이며, 실 샌드박스 응답과의 전수 대조 전까지 A1 완료로 치지 않는다
- [x] 같은 paymentKey 동시 승인 32건 중 정확히 1건만 성공한다 — `PaymentStoreConcurrencyTest`
- [x] 잔액 10,000원에 동시 취소 6,000원 2건 중 1건만 성공한다 — `PaymentStoreConcurrencyTest`
- [x] 동시 부분취소 100건의 합계가 원금을 넘지 않는다 — `PaymentStoreConcurrencyTest`
- [x] 카카오페이 ready→approve 2단계 흐름과 재승인 거절 — `KakaoPayApiTest`
  - 응답 형태는 문서 기반 근사이며 error_code 숫자값은 -780 외 목 임시값
- [ ] A2 웹훅 시나리오 (정상·중복·역순·지연·유실)
- [ ] A3 장애 주입 (응답 지연·5xx·타임아웃 후 성공)
- [ ] A4 Testcontainers 모듈

## 구조 규약

PG사 단위 패키지 아래 MVC 레이어를 둔다. 새 결제사는 같은 모양의 패키지를 추가한다.

```
mock-pg/src/main/java/dev/paylab/mockpg/
├─ common/            # PG 공통 (Clock 등). 에러 포맷은 PG마다 달라 공통에 두지 않는다
├─ toss/              # 단건 승인형: confirm → done
│  ├─ controller/     # 엔드포인트 + 예외 → 규격 에러 응답
│  ├─ service/        # 승인·취소 규칙
│  ├─ repository/     # 저장 + paymentKey 단위 원자 연산(compute)
│  ├─ domain/  dto/   # Payment 모델 · 요청 레코드
│  └─ security/       # Basic base64("sk_test_...:")
└─ kakao/             # 2단계 승인형: ready → (사용자 승인) → approve
   └─ (toss 와 같은 레이어 구성 · Authorization: SECRET_KEY 방식)
```

엔드포인트 경로는 실제 PG와 동일하게 유지한다. 목을 쓰는 쪽은 base URL 만 바꾸면 된다.
경로가 겹치는 PG가 들어오면 그때 프로파일별 포트 분리로 푼다.

## 실행

```bash
./gradlew :mock-pg:test       # 전체 테스트
./gradlew :mock-pg:bootRun    # 목 서버 (:8090)
```

인증은 각 PG 방식 그대로입니다 (토스: Basic 시크릿, 카카오: `SECRET_KEY {key}`). 목 서버는 테스트·개발 키 형식만 받습니다.

## 키 정책

**실키는 어떤 형태로도 저장소에 넣지 않습니다.** 코드·테스트에 있는 `sk_test_paylab`,
`DEV_paylab_mock_key` 는 실재하지 않는 허구 문자열입니다. 실 샌드박스 대조 테스트(A1)가
실키를 필요로 하게 되면 환경 변수로만 주입하며, `.env`·로컬 설정 파일은 gitignore 대상입니다.

## 원칙

파일·설계 원칙은 기획서의 불변 원칙을 따릅니다. 요약: PG는 토스페이먼츠 하나만 깊게,
래퍼가 아니라 증명이 본체, 회사 도메인 재현 금지, UI 없음.
