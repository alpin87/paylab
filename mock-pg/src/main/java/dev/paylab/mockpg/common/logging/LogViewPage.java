package dev.paylab.mockpg.common.logging;

import java.util.List;

final class LogViewPage {

    private LogViewPage() {
    }

    static String render(List<String> recent) {
        StringBuilder initial = new StringBuilder();
        for (String line : recent) {
            initial.append(esc(line)).append('\n');
        }
        return """
                <!doctype html>
                <html lang="ko">
                <head>
                  <meta charset="utf-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1">
                  <title>[DEMO] 서버 로그</title>
                  <style>
                    body { margin: 0; background: #14161a; color: #d6dae0;
                           font-family: ui-monospace, SFMono-Regular, Menlo, monospace; }
                    header { position: sticky; top: 0; background: #1b1e24; border-bottom: 1px solid #2a2e36;
                             padding: 12px 18px; display: flex; align-items: center; gap: 12px; }
                    header h1 { font-size: 14px; margin: 0; font-weight: 600; color: #e8ebef; }
                    .dot { width: 8px; height: 8px; border-radius: 50%%; background: #3ddc84; }
                    .dot.off { background: #d95f5f; }
                    .grow { flex: 1; }
                    a, button { font: inherit; font-size: 12px; color: #9fb4ff; background: none;
                                border: 1px solid #333842; border-radius: 7px; padding: 5px 11px;
                                cursor: pointer; text-decoration: none; }
                    pre { margin: 0; padding: 16px 18px; font-size: 12.5px; line-height: 1.65;
                          white-space: pre-wrap; word-break: break-all; }
                    .t   { color: #6b727d; }
                    .toss  { color: #7aa2ff; }
                    .kakao { color: #f2c94c; }
                    .shop  { color: #7fd1a6; }
                    .hook  { color: #c792ea; }
                    .fault { color: #ff7b72; }
                    .idem  { color: #59c2c9; }
                    .load  { color: #ffa657; }
                  </style>
                </head>
                <body>
                  <header>
                    <span class="dot" id="dot"></span>
                    <h1>서버 로그 · flow</h1>
                    <span class="grow"></span>
                    <button onclick="clearLog()">지우기</button>
                    <a href="/mock/demo">상점</a>
                    <a href="/mock/demo/load">부하 테스트</a>
                  </header>
                  <pre id="out">%s</pre>
                  <script>
                    const out = document.getElementById('out');
                    const dot = document.getElementById('dot');
                    const atBottom = () =>
                      window.innerHeight + window.scrollY >= document.body.scrollHeight - 60;

                    function paint(text) {
                      // 시각과 태그에만 색을 준다. 내용은 그대로 둔다.
                      return text
                        .replace(/^(\\d{2}:\\d{2}:\\d{2}\\.\\d{3})/, '<span class="t">$1</span>')
                        .replace(/\\[(toss |kakao|shop |hook |fault|idem |load |mock )\\]/,
                                 (m, tag) => '<span class="' + tag.trim() + '">[' + tag + ']</span>');
                    }

                    function append(line) {
                      const stick = atBottom();
                      out.insertAdjacentHTML('beforeend', paint(escapeHtml(line)) + '\\n');
                      if (stick) window.scrollTo(0, document.body.scrollHeight);
                    }

                    function escapeHtml(s) {
                      return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
                    }

                    // 서버가 준 초기 내용에도 같은 색을 입힌다
                    out.innerHTML = out.textContent.split('\\n')
                      .filter(l => l.length).map(l => paint(escapeHtml(l))).join('\\n') + '\\n';
                    window.scrollTo(0, document.body.scrollHeight);

                    const es = new EventSource('/mock/demo/logs/stream');
                    es.onmessage = e => append(e.data);
                    es.onopen = () => dot.classList.remove('off');
                    es.onerror = () => dot.classList.add('off');

                    function clearLog() {
                      fetch('/mock/demo/logs/clear', { method: 'POST' })
                        .then(() => { out.innerHTML = ''; });
                    }
                  </script>
                </body>
                </html>
                """.formatted(initial);
    }

    private static String esc(String raw) {
        return raw == null ? "" : raw.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
