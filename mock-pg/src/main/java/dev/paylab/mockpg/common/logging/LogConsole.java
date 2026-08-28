package dev.paylab.mockpg.common.logging;

// 화면 아래에 붙는 로그 콘솔. 페이지를 옮겨다녀도 흐름을 같은 화면에서 좇을 수 있게
// 데모·결제창 모든 화면에 얹는다. 별도 창(/mock/demo/logs)은 크게 볼 때 쓴다.
public final class LogConsole {

    private static final int HEIGHT_PX = 170;

    private LogConsole() {
    }

    // <body> 끝에 그대로 붙이면 된다. 본문이 콘솔에 가리지 않도록 여백도 함께 넣는다.
    public static String snippet() {
        return """
                <style>
                  body { padding-bottom: %dpx; }
                  #logc { position: fixed; left: 0; right: 0; bottom: 0; z-index: 9999;
                          background: #14161a; color: #d6dae0; border-top: 1px solid #2a2e36;
                          font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
                          box-shadow: 0 -4px 20px rgba(0,0,0,.18); }
                  #logc header { display: flex; align-items: center; gap: 9px; padding: 6px 12px;
                                 background: #1b1e24; border-bottom: 1px solid #2a2e36; font-size: 11px; }
                  #logc .dot { width: 7px; height: 7px; border-radius: 50%%; background: #3ddc84; }
                  #logc .dot.off { background: #d95f5f; }
                  #logc .ttl { color: #e8ebef; font-weight: 600; white-space: nowrap; }
                  #logc .grow { flex: 1; }
                  /* 페이지 쪽 button { width:100%% } 같은 규칙에 눌리지 않게 콘솔 안에서 다시 잡는다 */
                  #logc a, #logc button { font: inherit; font-size: 11px; color: #9fb4ff; background: none;
                            border: 1px solid #333842; border-radius: 6px; padding: 3px 9px;
                            cursor: pointer; text-decoration: none; width: auto; margin: 0;
                            display: inline-block; white-space: nowrap; }
                  #logc pre { margin: 0; height: %dpx; overflow-y: auto; padding: 9px 12px;
                              font-size: 11.5px; line-height: 1.6; white-space: pre-wrap;
                              word-break: break-all; }
                  #logc.min pre { display: none; }
                  #logc.min { }
                  .lt { color: #6b727d; }
                  .toss { color: #7aa2ff; } .kakao { color: #f2c94c; } .shop { color: #7fd1a6; }
                  .hook { color: #c792ea; } .fault { color: #ff7b72; } .idem { color: #59c2c9; }
                  .load { color: #ffa657; } .mock { color: #a0a6b0; }
                </style>
                <div id="logc">
                  <header>
                    <span class="dot" id="logc-dot"></span>
                    <span class="ttl">서버 로그</span>
                    <span class="grow"></span>
                    <button onclick="logcToggle()" id="logc-tg">접기</button>
                    <button onclick="logcClear()">지우기</button>
                    <a href="/mock/demo/logs" target="_blank">크게 보기</a>
                  </header>
                  <pre id="logc-out"></pre>
                </div>
                <script>
                  (function () {
                    const box = document.getElementById('logc');
                    const out = document.getElementById('logc-out');
                    const dot = document.getElementById('logc-dot');
                    const esc = s => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
                    const paint = t => esc(t)
                      .replace(/^(\\d{2}:\\d{2}:\\d{2}\\.\\d{3})/, '<span class="lt">$1</span>')
                      .replace(/\\[(toss |kakao|shop |hook |fault|idem |load |mock )\\]/,
                               (m, g) => '<span class="' + g.trim() + '">[' + g + ']</span>');

                    function add(line) {
                      const stick = out.scrollTop + out.clientHeight >= out.scrollHeight - 30;
                      out.insertAdjacentHTML('beforeend', paint(line) + '\\n');
                      if (stick) out.scrollTop = out.scrollHeight;
                    }

                    // 페이지를 옮겨와도 직전 흐름이 보여야 이어서 읽을 수 있다
                    fetch('/mock/demo/logs/recent')
                      .then(r => r.json())
                      .then(lines => { lines.forEach(add); out.scrollTop = out.scrollHeight; })
                      .catch(() => {});

                    const es = new EventSource('/mock/demo/logs/stream');
                    es.onmessage = e => add(e.data);
                    es.onopen = () => dot.classList.remove('off');
                    es.onerror = () => dot.classList.add('off');

                    // 접힘 상태는 페이지를 넘어가도 유지한다
                    if (localStorage.getItem('logc-min') === '1') {
                      box.classList.add('min');
                      document.body.style.paddingBottom = '34px';
                      document.getElementById('logc-tg').textContent = '펼치기';
                    }
                    window.logcToggle = function () {
                      const min = box.classList.toggle('min');
                      localStorage.setItem('logc-min', min ? '1' : '0');
                      document.body.style.paddingBottom = min ? '34px' : '%dpx';
                      document.getElementById('logc-tg').textContent = min ? '펼치기' : '접기';
                    };
                    window.logcClear = function () {
                      fetch('/mock/demo/logs/clear', { method: 'POST' }).then(() => out.innerHTML = '');
                    };
                  })();
                </script>
                """.formatted(HEIGHT_PX + 34, HEIGHT_PX, HEIGHT_PX + 34);
    }
}
