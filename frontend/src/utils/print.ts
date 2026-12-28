import DOMPurify from 'dompurify'

/**
 * 单据标准打印工具（@media print + 独立 iframe 渲染，避免打印侧边栏与遮罩）
 */
const PRINT_CSS = `
  @page { size: A4; margin: 14mm; }
  * { box-sizing: border-box; }
  html, body {
    margin: 0;
    padding: 0;
    background: #fff;
    color: #0f172a;
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", "PingFang SC", "Microsoft YaHei", sans-serif;
    font-size: 13px;
    line-height: 1.5;
    -webkit-print-color-adjust: exact;
    print-color-adjust: exact;
  }
  .print-sheet {
    width: 100%;
    max-width: 780px;
    margin: 0 auto;
    color: #0f172a;
  }
  .print-header {
    text-align: center;
    padding-bottom: 12px;
    margin-bottom: 14px;
    border-bottom: 2px solid #0f172a;
  }
  .print-company {
    font-size: 14px;
    color: #475569;
    margin-bottom: 4px;
  }
  .print-doc-title {
    font-size: 22px;
    font-weight: 700;
    letter-spacing: 2px;
    margin: 0;
  }
  .print-meta {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 6px 20px;
    margin-bottom: 14px;
    font-size: 13px;
  }
  .print-meta-item {
    display: flex;
    gap: 6px;
  }
  .print-meta-label {
    color: #475569;
    white-space: nowrap;
  }
  .print-meta-val {
    font-weight: 600;
    color: #0f172a;
    word-break: break-all;
  }
  .print-table {
    width: 100%;
    border-collapse: collapse;
    margin-bottom: 14px;
    font-size: 12.5px;
  }
  .print-table th,
  .print-table td {
    border: 1px solid #cbd5e1;
    padding: 7px 9px;
    text-align: left;
  }
  .print-table th {
    background: #f1f5f9;
    font-weight: 600;
    color: #1e293b;
  }
  .print-table td.num,
  .print-table th.num {
    text-align: right;
    font-variant-numeric: tabular-nums;
  }
  .print-table td.center,
  .print-table th.center {
    text-align: center;
  }
  .print-total-row td {
    font-weight: 700;
    background: #f8fafc;
  }
  .print-remark {
    margin-bottom: 18px;
    padding: 8px 10px;
    border: 1px dashed #cbd5e1;
    border-radius: 6px;
    font-size: 12.5px;
    color: #334155;
  }
  .print-signs {
    display: grid;
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 16px;
    margin-top: 28px;
    padding-top: 12px;
    font-size: 12.5px;
  }
  .print-sign-item {
    border-bottom: 1px solid #94a3b8;
    padding-bottom: 22px;
    color: #334155;
  }
  .print-footer-note {
    margin-top: 14px;
    font-size: 11px;
    color: #64748b;
    display: flex;
    justify-content: space-between;
  }
  @media print {
    body { margin: 0; }
    .no-print { display: none !important; }
  }
`


/** 严格转义 HTML 文本与属性中的 & < > " ' */
export function escapeHtml(value: unknown): string {
  return String(value ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;')
}

export function printElement(el: HTMLElement | null, title = '单据打印'): void {
  if (!el) return
  const iframe = document.createElement('iframe')
  iframe.style.position = 'fixed'
  iframe.style.right = '0'
  iframe.style.bottom = '0'
  iframe.style.width = '0'
  iframe.style.height = '0'
  iframe.style.border = '0'
  iframe.setAttribute('aria-hidden', 'true')
  document.body.appendChild(iframe)

  const doc = iframe.contentDocument || iframe.contentWindow?.document
  const win = iframe.contentWindow
  if (!doc || !win) {
    iframe.remove()
    window.print()
    return
  }

  // 仅清洗业务 HTML；打印样式来自受控静态模板，避免 DOMPurify 丢掉 <style> 排版
  const safeBody = DOMPurify.sanitize(el.innerHTML, {
    USE_PROFILES: { html: true },
    FORBID_TAGS: ['script', 'iframe', 'object', 'embed', 'form', 'link', 'meta', 'base'],
    FORBID_ATTR: ['srcdoc']
  })

  doc.open()
  doc.write(`<!doctype html>
<html lang="zh-CN">
<head>
  <meta charset="utf-8" />
  <title>${escapeHtml(title)}</title>
  <style>${PRINT_CSS}</style>
</head>
<body>
  <div class="print-sheet">${safeBody}</div>
</body>
</html>`)
  doc.close()

  const cleanup = () => {
    setTimeout(() => {
      if (iframe.parentNode) iframe.parentNode.removeChild(iframe)
    }, 300)
  }

  win.onafterprint = cleanup
  setTimeout(() => {
    win.focus()
    win.print()
    setTimeout(cleanup, 60000)
  }, 120)
}
