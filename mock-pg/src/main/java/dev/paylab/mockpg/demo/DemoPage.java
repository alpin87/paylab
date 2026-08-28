package dev.paylab.mockpg.demo;

import dev.paylab.mockpg.common.logging.LogConsole;
import java.util.List;

// 데모 상점 화면. 이 패키지는 PG 가 아니라 **가맹점** 역할이다 —
// 흐름(상품 → PG 선택 → 결제창 → 승인)을 눈으로 보여주려고 목 안에 얹어 두었을 뿐이고,
// payment-core 가 생기면 그쪽 사용 예제로 옮긴다.
final class DemoPage {

    private static final String STYLE = """
              :root { color-scheme: light dark; }
              body { font-family: system-ui, -apple-system, "Apple SD Gothic Neo", sans-serif;
                     margin: 0; display: grid; place-items: center; min-height: 100vh;
                     background: #f4f5f7; color: #1b1c1f; padding: 32px 0; }
              .card { width: min(480px, 92vw); background: #fff; border-radius: 16px; padding: 28px;
                      box-shadow: 0 8px 32px rgba(0,0,0,.12); }
              .badge { display: inline-block; background: #e4edff; color: #24408e; font-weight: 700;
                       font-size: 12px; letter-spacing: .04em; padding: 4px 10px; border-radius: 999px; }
              .item { display: flex; gap: 14px; align-items: center; padding: 14px 0;
                      border-bottom: 1px solid #eceef2; }
              .item:last-of-type { border-bottom: 0; }
              .thumb { width: 56px; height: 56px; border-radius: 12px; flex: none; display: grid;
                       place-items: center; font-size: 26px;
                       background: linear-gradient(135deg, #dfe6f5, #c9d6ef); }
              .grow { flex: 1; min-width: 0; }
              .name { font-weight: 600; font-size: 15px; }
              .sub { font-size: 12px; color: #7a7d84; margin-top: 2px; }
              .price { font-weight: 700; font-size: 15px; white-space: nowrap; }
              .stock-out { color: #c0392b; }
              h1 { font-size: 19px; margin: 16px 0 4px; }
              .amount { font-size: 28px; font-weight: 700; margin: 6px 0 18px; }
              button { width: 100%; padding: 13px; font-size: 15px; font-weight: 600;
                       border-radius: 10px; border: 1px solid #d5d7dd; background: #fff;
                       color: #1b1c1f; cursor: pointer; }
              button.primary { background: #2f6df6; border-color: #2f6df6; color: #fff; }
              button.kakao { background: #fee500; border-color: #fee500; color: #191600; }
              button:disabled { opacity: .45; cursor: not-allowed; }
              button.small { width: auto; padding: 9px 16px; font-size: 13px; }
              form { margin: 0 0 10px; }
              form.inline { margin: 0; display: flex; gap: 8px; align-items: center; }
              select { padding: 9px; border-radius: 8px; border: 1px solid #d5d7dd; font-size: 13px; }
              dl { display: grid; grid-template-columns: auto 1fr; gap: 6px 12px;
                   font-size: 13px; color: #5b5d63; margin: 16px 0 20px; }
              dd { margin: 0; text-align: right; word-break: break-all; }
              .ok { color: #1a7f45; font-weight: 700; }
              .ng { color: #c0392b; font-weight: 700; }
              a { display: inline-block; margin-top: 14px; font-size: 13px; color: #2f6df6; }
            """;

    private DemoPage() {
    }

    record Row(Product product, int stock) {
    }

    static String catalog(List<Row> rows) {
        StringBuilder items = new StringBuilder();
        for (Row row : rows) {
            boolean soldOut = row.stock() <= 0;
            items.append("""
                    <div class="item">
                      <div class="thumb">%s</div>
                      <div class="grow">
                        <div class="name">%s</div>
                        <div class="sub">%s · 재고 <span class="%s">%d개</span></div>
                      </div>
                      <div class="grow" style="text-align:right">
                        <div class="price">%s원</div>
                        <form class="inline" method="post" action="/mock/demo/order" style="justify-content:flex-end;margin-top:8px">
                          <input type="hidden" name="productId" value="%s">
                          <select name="quantity">%s</select>
                          <button type="submit" class="primary small"%s>바로 구매</button>
                        </form>
                      </div>
                    </div>
                    """.formatted(row.product().emoji(), escape(row.product().name()),
                    escape(row.product().description()), soldOut ? "stock-out" : "", row.stock(),
                    comma(row.product().price()), escape(row.product().id()),
                    quantityOptions(row.stock()), soldOut ? " disabled" : ""));
        }
        return page("데모 상점", """
                <span class="badge">DEMO 상점 · 가맹점 역할</span>
                <h1>상품</h1>
                %s
                <a href="/mock/demo/load">동시에 몰리면 어떻게 되나 (부하 테스트) →</a>
                """.formatted(items));
    }

    private static String quantityOptions(int stock) {
        int max = Math.min(Math.max(stock, 1), 5);
        StringBuilder options = new StringBuilder();
        for (int i = 1; i <= max; i++) {
            options.append("<option value=\"%d\">%d개</option>".formatted(i, i));
        }
        return options.toString();
    }

    static String pgChoice(String orderId, String orderName, int quantity, long amount) {
        return page("결제수단 선택", """
                <span class="badge">DEMO 상점 · 결제수단 선택</span>
                <h1>%s</h1>
                <div class="amount">%s원</div>
                <dl><dt>수량</dt><dd>%d개</dd><dt>주문번호</dt><dd>%s</dd></dl>
                <form method="post" action="/mock/demo/pay/toss">
                  <input type="hidden" name="orderId" value="%s">
                  <button type="submit" class="primary">토스페이먼츠로 결제</button>
                </form>
                <form method="post" action="/mock/demo/pay/kakao">
                  <input type="hidden" name="orderId" value="%s">
                  <button type="submit" class="kakao">카카오페이로 결제</button>
                </form>
                <a href="/mock/demo">← 상품으로 돌아가기</a>
                """.formatted(escape(orderName), comma(amount), quantity, escape(orderId),
                escape(orderId), escape(orderId)));
    }

    static String result(boolean success, String title, String detailRows) {
        return page(success ? "결제 완료" : "결제 실패", """
                <span class="badge">DEMO 상점 · 승인 결과</span>
                <h1 class="%s">%s</h1>
                <dl>%s</dl>
                <a href="/mock/demo">← 처음으로</a>
                """.formatted(success ? "ok" : "ng", escape(title), detailRows));
    }

    static String row(String label, String value) {
        return "<dt>%s</dt><dd>%s</dd>".formatted(escape(label), escape(value));
    }

    private static String page(String title, String body) {
        return """
                <!doctype html>
                <html lang="ko">
                <head>
                  <meta charset="utf-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1">
                  <title>[DEMO] %s</title>
                  <style>%s</style>
                </head>
                <body><main class="card">%s</main>%s</body>
                </html>
                """.formatted(escape(title), STYLE, body, LogConsole.snippet());
    }

    private static String comma(long amount) {
        return String.format("%,d", amount);
    }

    static String escape(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
