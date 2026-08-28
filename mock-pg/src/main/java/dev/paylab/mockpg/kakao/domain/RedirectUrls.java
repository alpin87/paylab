package dev.paylab.mockpg.kakao.domain;

// ready 요청이 준 리다이렉트 주소들. 규격상 필수 필드인데 결제창이 없을 때는 쓸 데가 없어
// 받기만 하고 버렸다. 목 결제창이 생기면서 실제로 이 주소로 돌려보낸다.
public record RedirectUrls(String approvalUrl, String cancelUrl, String failUrl) {
}
