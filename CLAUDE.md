# paylab

결제 승인부터 정산 마감까지, 증명과 함께 만드는 결제·정산 랩.
기준 문서: `~/Desktop/paylab-기획서.md` (개인 문서, 저장소에 넣지 않음 — 이 CLAUDE.md 가 공개용 요약)

## 불변 원칙 (요약)

1. **실키는 어떤 형태로도 커밋 금지.** 코드·테스트의 키는 허구 문자열만. 실키는 환경 변수로만.
2. **깊이는 toss 에만.** kakao 는 패키지 규약 검증용 최소 구현 — 웹훅·장애 주입을 넣지 않는다.
3. **모든 주장에는 테스트가 붙는다.** README 의 "증명하는 것들" 체크리스트 = 테스트 목록.
4. **회사 도메인 재현 금지, UI 없음, 어드민 없음.**
5. 구현은 AI 가 하되, 증명 단위마다 소유자 리뷰를 게이트로 둔다.

## 구조 규약

PG사 = 패키지 (`mockpg/toss`, `mockpg/kakao`), 각 아래 controller·service·repository·domain·dto·security.
repository 는 저장 + 키 단위 원자 연산(compute)만, 규칙은 service 가 compute 람다로 전달한다
(레이어링과 직렬화 지점을 동시에 유지하는 핵심 규약). 엔드포인트 경로는 실제 PG 와 동일하게.

## 현재 상태 (2026-08-27)

- mock-pg/toss: confirm·cancel·조회 + Basic 인증 + 동시성 3종 증명 — A1 일부 완료
  (문서 기반 근사. 실 샌드박스 전수 대조가 A1 의 남은 절반)
- mock-pg/kakao: ready→approve·부분취소·SECRET_KEY 인증 — 최소 구현 완료
- 테스트 15개 전부 통과. `./gradlew :mock-pg:test`

## 다음 작업 (순서대로)

1. **A2**: toss 웹훅 발송 — 정상·중복·역순·N초 지연·유실 시나리오 (toss 에만)
2. **A3**: 장애 주입 — 응답 지연·5xx·타임아웃 후 성공(응답 유실)
3. **A4**: Testcontainers 모듈
4. 이후 payment-core (B1~B6) — 기획서 로드맵 참조

## 빌드 주의

- Spring Boot 4 + Jackson 3: ObjectMapper 는 `tools.jackson.databind`, 애너테이션은 `com.fasterxml` 유지
- Boot 4 에서 MockMvc 자동구성이 재배치됨 → 테스트는 `MockMvcBuilders.webAppContextSetup(...).addFilters(...)` 사용
- `spring.jackson.serialization.write-dates-as-timestamps` 는 Jackson 3 에서 사라짐 (설정 넣지 말 것)
