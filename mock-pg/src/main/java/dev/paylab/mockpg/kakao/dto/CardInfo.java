package dev.paylab.mockpg.kakao.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

// 승인 응답의 card_info — 12키 전부 String 이 규격이다.
// 목은 카드 원천사를 재현하지 않으므로 문서 예시값을 고정으로 내려준다.
// 규격상 12키가 모두 String 이다 — 값이 없는 키는 null 로 내보내지 않고 아예 뺀다
// (공식 예시도 card_item_code 를 싣지 않는다).
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CardInfo(
        @JsonProperty("kakaopay_purchase_corp") String purchaseCorp,
        @JsonProperty("kakaopay_purchase_corp_code") String purchaseCorpCode,
        @JsonProperty("kakaopay_issuer_corp") String issuerCorp,
        @JsonProperty("kakaopay_issuer_corp_code") String issuerCorpCode,
        String bin,
        @JsonProperty("card_type") String cardType,
        @JsonProperty("install_month") String installMonth,
        @JsonProperty("approved_id") String approvedId,
        @JsonProperty("card_mid") String cardMid,
        @JsonProperty("interest_free_install") String interestFreeInstall,
        @JsonProperty("installment_type") String installmentType,
        @JsonProperty("card_item_code") String cardItemCode
) {

    public static CardInfo mockCard() {
        return new CardInfo("비씨카드", "104", "수협은행", "212", "621640", "체크",
                "00", "12345678", "123456789", "N", "CARD_INSTALLMENT", null);
    }
}
