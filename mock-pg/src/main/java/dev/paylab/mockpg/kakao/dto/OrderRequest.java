package dev.paylab.mockpg.kakao.dto;

// 주문조회 요청은 cid·tid 뿐이다 (cid_secret 은 선택).
public record OrderRequest(String cid, String tid) {
}
