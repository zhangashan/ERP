const http = require('http');
const fs = require('fs');
const path = require('path');

const DIST = fs.realpathSync(path.resolve('F:\\ERP\\frontend\\dist'));
const DIST_PREFIX = DIST.endsWith(path.sep) ? DIST : DIST + path.sep;
const BACKEND_HOST = '127.0.0.1';
const BACKEND_PORT = 18080;
const PORT = 5173;

const MIME = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'application/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.webp': 'image/webp',
  '.ico': 'image/x-icon',
  '.woff2': 'font/woff2',
  '.woff': 'font/woff',
  '.ttf': 'font/ttf'
};

const server = http.createServer((req, res) => {
  const rawUrlPath = (req.url || '/').split('?')[0];
  let urlPath;
  try {
    urlPath = decodeURIComponent(rawUrlPath);
  } catch {
    res.writeHead(400, { 'Content-Type': 'text/plain; charset=utf-8' });
    res.end('Bad Request');
    return;
  }

  if (urlPath.includes('\0')) {
    res.writeHead(400, { 'Content-Type': 'text/plain; charset=utf-8' });
    res.end('Bad Request');
    return;
  }

  if (urlPath.startsWith('/api/') || urlPath === '/api' || urlPath.startsWith('/uploads/')) {
    const cleanHeaders = { ...req.headers };
    delete cleanHeaders['x-forwarded-for'];
    delete cleanHeaders['x-real-ip'];
    delete cleanHeaders['forwarded'];
    const remoteIp = req.socket && req.socket.remoteAddress ? req.socket.remoteAddress : '127.0.0.1';
    cleanHeaders['x-forwarded-for'] = remoteIp;
    cleanHeaders['host'] = `${BACKEND_HOST}:${BACKEND_PORT}`;

    const proxyReq = http.request({
      hostname: BACKEND_HOST,
      port: BACKEND_PORT,
      path: req.url,
      method: req.method,
      headers: cleanHeaders
    }, (proxyRes) => {
      res.writeHead(proxyRes.statusCode || 502, proxyRes.headers);
      proxyRes.pipe(res);
    });
    proxyReq.on('error', () => {
      res.writeHead(502, { 'Content-Type': 'application/json; charset=utf-8' });
      res.end(JSON.stringify({ code: 50200, message: '上游服务暂不可用，请稍后重试' }));
    });
    req.pipe(proxyReq);
    return;
  }

  const relPath = urlPath === '/' ? 'index.html' : urlPath.replace(/^[/\\]+/, '');
  const resolved = path.resolve(DIST, relPath);
  if (resolved !== DIST && !resolved.startsWith(DIST_PREFIX)) {
    res.writeHead(403, { 'Content-Type': 'text/plain; charset=utf-8' });
    res.end('Forbidden');
    return;
  }

  let filePath = resolved;
  if (!fs.existsSync(filePath) || fs.statSync(filePath).isDirectory()) {
    filePath = path.join(DIST, 'index.html');
  }
  const realFile = fs.realpathSync(filePath);
  if (realFile !== DIST && !realFile.startsWith(DIST_PREFIX)) {
    res.writeHead(403, { 'Content-Type': 'text/plain; charset=utf-8' });
    res.end('Forbidden');
    return;
  }

  const ext = path.extname(realFile).toLowerCase();
  res.writeHead(200, {
    'Content-Type': MIME[ext] || 'application/octet-stream',
    'X-Content-Type-Options': 'nosniff',
    'X-Frame-Options': 'SAMEORIGIN'
  });
  fs.createReadStream(realFile).pipe(res);
});

server.listen(PORT, '127.0.0.1', () => {
  console.log(`Smart ERP hardened preview listening on http://127.0.0.1:${PORT} -> backend ${BACKEND_PORT}`);
});
