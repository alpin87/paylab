package dev.paylab.mockpg.demo;

import dev.paylab.mockpg.common.logging.LogConsole;
import java.util.List;

final class LoadTestPage {

    record Outcome(Product product, LoadRunner.Result result, int quantity,
                   int stock, int sold, int remaining) {

        // 재고보다 많이 팔렸거나 재고가 음수면 이중 판매다 — 이 화면의 존재 이유다
        boolean overSold() {
            return sold > stock || remaining < 0;
        }
    }

    private LoadTestPage() {
    }

    static String form(List<Product> products, Outcome outcome, String error) {
        StringBuilder options = new StringBuilder();
        for (Product product : products) {
            options.append("<option value=\"%s\">%s (%s원)</option>"
                    .formatted(esc(product.id()), esc(product.name()), comma(product.price())));
        }
        return """
                <!doctype html>
                <html lang="ko">
                <head>
                  <meta charset="utf-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1">
                  <title>[DEMO] 부하 테스트</title>
                  <style>
                    :root { color-scheme: light dark; }
                    body { font-family: system-ui, -apple-system, "Apple SD Gothic Neo", sans-serif;
                           margin: 0; display: grid; place-items: center; min-height: 100vh;
                           background: #f4f5f7; color: #1b1c1f; padding: 32px 0; }
                    .card { width: min(520px, 92vw); background: #fff; border-radius: 16px; padding: 28px;
                            box-shadow: 0 8px 32px rgba(0,0,0,.12); }
                    .badge { display: inline-block; background: #ffe8e8; color: #8e2424; font-weight: 700;
                             font-size: 12px; letter-spacing: .04em; padding: 4px 10px; border-radius: 999px; }
                    h1 { font-size: 19px; margin: 16px 0 6px; }
                    p.desc { font-size: 13px; color: #5b5d63; line-height: 1.6; margin: 0 0 20px; }
                    label { display: block; font-size: 13px; color: #5b5d63; margin: 12px 0 5px; }
                    input, select { width: 100%%; padding: 11px; border-radius: 9px;
                                    border: 1px solid #d5d7dd; font-size: 14px; box-sizing: border-box; }
                    button { width: 100%%; padding: 14px; font-size: 15px; font-weight: 600; margin-top: 20px;
                             border-radius: 10px; border: 0; background: #d64545; color: #fff; cursor: pointer; }
                    .result { margin-top: 24px; padding-top: 20px; border-top: 1px solid #eceef2; }
                    .verdict { font-size: 16px; font-weight: 700; margin-bottom: 14px; }
                    .ok { color: #1a7f45; }
                    .ng { color: #c0392b; }
                    dl { display: grid; grid-template-columns: auto 1fr; gap: 7px 12px; font-size: 13px;
                         color: #5b5d63; margin: 0; }
                    dd { margin: 0; text-align: right; font-variant-numeric: tabular-nums; }
                    .err { background: #fdecec; color: #8e2424; font-size: 13px; padding: 10px 12px;
                           border-radius: 8px; margin-top: 14px; }
                    a { display: inline-block; margin-top: 18px; font-size: 13px; color: #2f6df6; }
                  </style>
                </head>
                <body><main class="card">
                  <span class="badge">DEMO · 부하 테스트</span>
                  <h1>동시에 몰리면 어떻게 되나</h1>
                  <p class="desc">재고를 정해두고 그보다 많은 사람이 동시에 사면, 재고보다 많이 팔리는지
                  확인합니다. 주문부터 결제 승인까지 전 구간을 태우므로 상점의 재고 처리와
                  PG 의 승인 원자성이 함께 검증됩니다.</p>
                  <form method="post" action="/mock/demo/load">
                    <label>상품</label>
                    <select name="productId">%s</select>
                    <label>재고 (테스트 시작 시 이 값으로 맞춥니다)</label>
                    <input type="number" name="stock" value="10" min="0" max="10000">
                    <label>동시 사용자 수 (최대 %d)</label>
                    <input type="number" name="users" value="100" min="1" max="%d">
                    <label>1인당 구매 수량</label>
                    <input type="number" name="quantity" value="1" min="1" max="100">
                    <button type="submit">부하 걸기</button>
                  </form>
                  %s
                  %s
                  <a href="/mock/demo">← 상점으로</a>
                </main>%s</body>
                </html>
                """.formatted(options, LoadRunner.MAX_USERS, LoadRunner.MAX_USERS,
                error == null ? "" : "<div class=\"err\">" + esc(error) + "</div>",
                outcome == null ? "" : result(outcome), LogConsole.snippet());
    }

    private static String result(Outcome outcome) {
        LoadRunner.Result r = outcome.result();
        boolean overSold = outcome.overSold();
        String verdict = overSold
                ? "<div class=\"verdict ng\">이중 판매 발생 — 재고보다 많이 팔렸습니다</div>"
                : "<div class=\"verdict ok\">이중 판매 없음 — 재고 한도 안에서만 팔렸습니다</div>";
        return """
                <div class="result">
                  %s
                  <dl>
                    <dt>상품</dt><dd>%s · 1인 %d개</dd>
                    <dt>재고 → 판매 → 남음</dt><dd>%d → %d → %d</dd>
                    <dt>동시 사용자</dt><dd>%d명</dd>
                    <dt>구매 성공 / 재고부족 거절</dt><dd>%d / %d</dd>
                    <dt>오류</dt><dd>%d</dd>
                    <dt>소요 시간</dt><dd>%dms</dd>
                    <dt>처리량</dt><dd>%.0f건/초</dd>
                    <dt>지연 p50 / p95 / 최대</dt><dd>%dms / %dms / %dms</dd>
                  </dl>
                </div>
                """.formatted(verdict, esc(outcome.product().name()), outcome.quantity(),
                outcome.stock(), outcome.sold(), outcome.remaining(),
                r.users(), r.success(), r.rejected(), r.failed(),
                r.elapsedMillis(), r.throughputPerSecond(), r.p50(), r.p95(), r.max());
    }

    private static String comma(long value) {
        return String.format("%,d", value);
    }

    private static String esc(String raw) {
        return raw == null ? "" : raw.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }
}
