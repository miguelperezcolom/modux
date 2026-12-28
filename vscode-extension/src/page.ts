/** The page that hosts the editor: the same bundle as in IntelliJ, with `moduxBridge` over messages. */
export function page({ script, source, nonce, language }: { script: string; source: string; nonce: string; language: string }): string {
  return `<!doctype html>
<html lang="${/^[A-Za-z0-9-]+$/.test(language) ? language : 'en'}">
  <head>
    <meta charset="utf-8">
    <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src ${source} 'nonce-${nonce}'; style-src ${source} 'unsafe-inline'; img-src ${source} data: blob:; font-src ${source} data:;">
    <style>
      html { color-scheme: light; scrollbar-color: #c4cad4 #f6f8fb; }
      html, body { margin: 0; padding: 0; height: 100%; overflow: hidden; background: #fff; color: #1f2937; }
      #root { height: 100%; }
    </style>
  </head>
  <body>
    <div id="root"><modux-archi-ide></modux-archi-ide></div>
    <script nonce="${nonce}">
      (() => {
        const host = acquireVsCodeApi(), waiting = new Map();
        let last = 0;
        window.moduxBridge = (request) => new Promise((resolve, reject) => {
          waiting.set(++last, { resolve, reject });
          host.postMessage({ ask: last, request });
        });
        // VS Code keeps these keys for the document: a text field would never undo what is typed in it
        window.addEventListener('keydown', (e) => {
          const key = e.key.toLowerCase(), field = e.composedPath()[0];
          if (!(e.ctrlKey || e.metaKey) || e.altKey || (key !== 'z' && key !== 'y') || !field?.matches?.('input, textarea, [contenteditable]')) return;
          e.preventDefault();
          document.execCommand(key === 'y' || e.shiftKey ? 'redo' : 'undo');
        }, true);
        window.addEventListener('message', async ({ data }) => {
          if (data.answer) {
            const { resolve, reject } = waiting.get(data.answer) ?? {};
            waiting.delete(data.answer);
            if (data.error === undefined) resolve?.(data.value); else reject?.(new Error(data.error));
          } else if (data.call) {
            try { await window[data.call]?.(...data.args); } catch (e) { console.error(e); }
            host.postMessage({ called: data.id });
          }
        });
      })();
    </script>
    <script type="module" src="${script}"></script>
  </body>
</html>
`;
}
