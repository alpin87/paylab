package dev.paylab.mockpg.kakao.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

// amount · approved_cancel_amount · canceled_amount · cancel_available_amount 가
// 모두 같은 하위 키 6개를 쓴다 (규격 확인 — kakao/GUIDE.md).
public record Amount(
        long total,
        @JsonProperty("tax_free") long taxFree,
        long vat,
        long point,
        long discount,
        @JsonProperty("green_deposit") long greenDeposit
) {

    public static Amount of(long total, long taxFree, long vat) {
        return new Amount(total, taxFree, vat, 0, 0, 0);
    }

    // 잔여(취소 가능) 금액. 취소 시점에 "취소 구성 ⊆ 원 결제 구성" 불변식을 지키므로
    // 여기서는 단순 뺄셈이면 충분하고 음수가 나올 수 없다.
    // 전액 취소된 건은 자동계산 부가세의 반올림 잔여가 남을 수 있어 명시적으로 0으로 맞춘다.
    public static Amount remaining(long total, long taxFree, long vat,
                                   long canceledTotal, long canceledTaxFree, long canceledVat) {
        long remainingTotal = total - canceledTotal;
        if (remainingTotal == 0) {
            return Amount.of(0, 0, 0);
        }
        return Amount.of(remainingTotal, taxFree - canceledTaxFree, vat - canceledVat);
    }

    // vat 미전송 시 자동계산: (총액 − 비과세) / 11 반올림
    public static long autoVat(long total, long taxFree) {
        return Math.round((total - taxFree) / 11.0);
    }
}
