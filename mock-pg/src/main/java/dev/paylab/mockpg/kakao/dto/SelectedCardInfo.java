package dev.paylab.mockpg.kakao.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

// 주문조회의 selected_card_info — 승인의 card_info 와 이름도 키도 다르다.
// bin 이 card_bin 이 되고, install_month 가 String 이 아니라 Integer 다 (규격 확인).
public record SelectedCardInfo(
        @JsonProperty("card_bin") String cardBin,
        @JsonProperty("install_month") Integer installMonth,
        @JsonProperty("installment_type") String installmentType,
        @JsonProperty("card_corp_name") String cardCorpName,
        @JsonProperty("interest_free_install") String interestFreeInstall
) {

    public static SelectedCardInfo mockCard() {
        return new SelectedCardInfo("621640", 0, "CARD_INSTALLMENT", "비씨카드", "N");
    }
}
