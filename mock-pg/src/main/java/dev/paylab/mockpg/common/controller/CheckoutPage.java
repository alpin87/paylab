package dev.paylab.mockpg.common.controller;

import dev.paylab.mockpg.common.logging.LogConsole;
import java.util.List;

// 목 결제창의 HTML. 실물 결제창의 외형을 베끼지 않는다 — 화면에 MOCK 임을 크게 밝히고,
// 사용자가 성공·실패를 직접 고를 수 있게만 한다. 상표나 디자인을 흉내 내면
// 규격 재현이 아니라 모방이 되고, 증명할 것도 없다.
public final class CheckoutPage {

    public record Action(String label, String formAction, boolean primary) {
    }

    private CheckoutPage() {
    }

    public static String render(String pgName, String orderName, long amount, String orderId,
                                List<Action> actions) {
        StringBuilder buttons = new StringBuilder();
        for (Action action : actions) {
            buttons.append("""
                    <form method="post" action="%s">
                      <button type="submit" class="%s">%s</button>
                    </form>
                    """.formatted(escape(action.formAction()), action.primary() ? "primary" : "", escape(action.label())));
        }
        return """
                <!doctype html>
                <html lang="ko">
                <head>
                  <meta charset="utf-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1">
                  <title>[MOCK] %s 결제창</title>
                  <style>
                    :root { color-scheme: light dark; }
                    body { font-family: system-ui, -apple-system, "Apple SD Gothic Neo", sans-serif;
                           margin: 0; display: grid; place-items: center; min-height: 100vh;
                           background: #f4f5f7; color: #1b1c1f; }
                    .sheet { width: min(420px, 92vw); background: #fff; border-radius: 16px; padding: 28px;
                             box-shadow: 0 8px 32px rgba(0,0,0,.12); }
                    .badge { display: inline-block; background: #ffe8a3; color: #6b4e00; font-weight: 700;
                             font-size: 12px; letter-spacing: .04em; padding: 4px 10px; border-radius: 999px; }
                    h1 { font-size: 17px; margin: 16px 0 4px; }
                    .amount { font-size: 30px; font-weight: 700; margin: 8px 0 2px; }
                    dl { display: grid; grid-template-columns: auto 1fr; gap: 6px 12px;
                         font-size: 13px; color: #5b5d63; margin: 18px 0 22px; }
                    dd { margin: 0; text-align: right; word-break: break-all; }
                    button { width: 100%%; padding: 14px; font-size: 15px; font-weight: 600;
                             border-radius: 10px; border: 1px solid #d5d7dd; background: #fff;
                             color: #1b1c1f; cursor: pointer; }
                    button.primary { background: #2f6df6; border-color: #2f6df6; color: #fff; }
                    form { margin: 0 0 10px; }
                    p.note { font-size: 12px; color: #80838a; margin: 18px 0 0; line-height: 1.5; }
                  </style>
                </head>
                <body>
                  <main class="sheet">
                    <span class="badge">MOCK · 실제 결제가 아닙니다</span>
                    <h1>%s</h1>
                    <div class="amount">%s원</div>
                    <dl>
                      <dt>PG</dt><dd>%s</dd>
                      <dt>주문번호</dt><dd>%s</dd>
                    </dl>
                    %s
                    <p class="note">이 화면은 mock-pg 가 띄우는 가짜 결제창입니다.
                    실제 결제수단 인증은 일어나지 않으며, 버튼을 누르면 가맹점 주소로 되돌아갑니다.</p>
                  </main>
                  %s
                </body>
                </html>
                """.formatted(escape(pgName), escape(orderName), formatAmount(amount),
                escape(pgName), escape(orderId), buttons, LogConsole.snippet());
    }

    private static String formatAmount(long amount) {
        return String.format("%,d", amount);
    }

    // 주문명·주문번호는 바깥에서 들어온 값이라 그대로 넣으면 HTML 이 깨지거나 스크립트가 섞인다
    private static String escape(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
