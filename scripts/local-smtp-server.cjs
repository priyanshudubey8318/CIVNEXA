/**
 * CIVNEXA Local SMTP Testing Service & Web Mailbox
 * 
 * Provides a lightweight, zero-dependency local SMTP server and web interface
 * for development and testing environments without requiring Docker or external mail relays.
 * 
 * - SMTP Service: Listening on port 1025 (RFC 5321 compliant)
 * - Web Mailbox & REST API: Listening on port 8025 (Mailpit/MailHog compatible)
 */

const net = require('net');
const http = require('http');

const SMTP_PORT = parseInt(process.env.SMTP_PORT || '1025', 10);
const HTTP_PORT = parseInt(process.env.HTTP_PORT || '8025', 10);
const HOST = process.env.SMTP_HOST || '127.0.0.1';

// In-memory message store with bounded capacity
const MAX_MESSAGES = 100;
const messages = [];

function extractOtp(text) {
  if (!text) return null;
  // Match 6 consecutive digits typically preceded by 'is: ', 'code: ', 'OTP: ', etc.
  const match = text.match(/(?:code(?: is)?|OTP(?: is)?|verification code:?)\s*[:\s]?\s*([0-9]{6})/i) ||
                text.match(/\b([0-9]{6})\b/);
  return match ? match[1] : null;
}

function parseHeaders(raw) {
  const headers = {};
  const lines = raw.split(/\r?\n/);
  let i = 0;
  for (; i < lines.length; i++) {
    const line = lines[i];
    if (line === '') {
      i++;
      break;
    }
    const idx = line.indexOf(':');
    if (idx > 0) {
      const key = line.substring(0, idx).trim().toLowerCase();
      const val = line.substring(idx + 1).trim();
      headers[key] = val;
    }
  }
  const body = lines.slice(i).join('\n');
  return { headers, body };
}

// -----------------------------------------------------------------------------
// SMTP SERVER (Port 1025)
// -----------------------------------------------------------------------------
const smtpServer = net.createServer((socket) => {
  let state = 'INIT';
  let mailFrom = '';
  let rcptTo = [];
  let dataBuffer = '';

  socket.setEncoding('utf8');
  socket.write(`220 localhost ESMTP CIVNEXA-LocalTestMailService\r\n`);

  socket.on('data', (chunk) => {
    if (state === 'DATA') {
      dataBuffer += chunk;
      // Check for <CRLF>.<CRLF>
      if (dataBuffer.includes('\r\n.\r\n') || dataBuffer.endsWith('\n.\n') || dataBuffer.endsWith('\n.\r\n')) {
        const cleanData = dataBuffer.replace(/\r?\n\.\r?\n?$/, '');
        const { headers, body } = parseHeaders(cleanData);
        const otp = extractOtp(body);

        const emailRecord = {
          id: `msg-${Date.now()}-${Math.random().toString(36).substring(2, 7)}`,
          from: mailFrom || headers['from'] || 'unknown',
          to: rcptTo.length > 0 ? rcptTo : [headers['to'] || 'unknown'],
          subject: headers['subject'] || '(No Subject)',
          headers: headers,
          raw: cleanData,
          body: body,
          otp: otp,
          receivedAt: new Date().toISOString(),
        };

        messages.unshift(emailRecord);
        if (messages.length > MAX_MESSAGES) {
          messages.pop();
        }

        console.log(`[SMTP] Received message for: ${emailRecord.to.join(', ')} | Subject: ${emailRecord.subject} | OTP detected: ${otp ? 'YES (' + otp.substring(0, 2) + '****)' : 'NO'}`);

        state = 'NORMAL';
        dataBuffer = '';
        socket.write('250 2.0.0 OK: message queued\r\n');
      }
      return;
    }

    const lines = chunk.split(/\r?\n/).filter(Boolean);
    for (const line of lines) {
      const upper = line.toUpperCase().trim();

      if (upper.startsWith('HELO') || upper.startsWith('EHLO')) {
        socket.write('250-localhost Hello [127.0.0.1]\r\n250-SIZE 10485760\r\n250-8BITMIME\r\n250 OK\r\n');
        state = 'NORMAL';
      } else if (upper.startsWith('MAIL FROM:')) {
        mailFrom = line.substring(10).replace(/[<>]/g, '').trim();
        rcptTo = [];
        socket.write('250 2.1.0 Sender OK\r\n');
      } else if (upper.startsWith('RCPT TO:')) {
        const rcpt = line.substring(8).replace(/[<>]/g, '').trim();
        rcptTo.push(rcpt);
        socket.write('250 2.1.5 Recipient OK\r\n');
      } else if (upper === 'DATA') {
        state = 'DATA';
        dataBuffer = '';
        socket.write('354 Start mail input; end with <CRLF>.<CRLF>\r\n');
      } else if (upper === 'RSET') {
        mailFrom = '';
        rcptTo = [];
        dataBuffer = '';
        state = 'NORMAL';
        socket.write('250 2.0.0 OK\r\n');
      } else if (upper === 'NOOP') {
        socket.write('250 2.0.0 OK\r\n');
      } else if (upper === 'QUIT') {
        socket.write('221 2.0.0 Bye\r\n');
        socket.end();
      } else {
        socket.write('500 5.5.1 Command unrecognized\r\n');
      }
    }
  });

  socket.on('error', (err) => {
    // Ignore client socket disconnects
  });
});

// -----------------------------------------------------------------------------
// HTTP MAILBOX & API SERVER (Port 8025)
// -----------------------------------------------------------------------------
const httpServer = http.createServer((req, res) => {
  const url = new URL(req.url, `http://${req.headers.host || 'localhost'}`);

  // CORS headers
  res.setHeader('Access-Control-Allow-Origin', '*');
  res.setHeader('Access-Control-Allow-Methods', 'GET, POST, DELETE, OPTIONS');
  res.setHeader('Access-Control-Allow-Headers', 'Content-Type');

  if (req.method === 'OPTIONS') {
    res.writeHead(204);
    res.end();
    return;
  }

  // Health endpoint
  if (url.pathname === '/health') {
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({
      status: 'UP',
      service: 'CIVNEXA Local SMTP Testing Service',
      smtpPort: SMTP_PORT,
      httpPort: HTTP_PORT,
      messageCount: messages.length,
      timestamp: new Date().toISOString(),
    }));
    return;
  }

  // REST API: GET /api/v1/messages or /api/messages
  if (url.pathname === '/api/v1/messages' || url.pathname === '/api/messages') {
    if (req.method === 'DELETE') {
      messages.length = 0;
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ success: true, message: 'Mailbox cleared', count: 0 }));
      return;
    }

    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({
      total: messages.length,
      messages: messages,
    }));
    return;
  }

  // REST API: GET /api/v1/messages/latest
  if (url.pathname === '/api/v1/messages/latest' || url.pathname === '/api/messages/latest') {
    const latest = messages[0] || null;
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify(latest));
    return;
  }

  // HTML Web Dashboard
  if (url.pathname === '/' || url.pathname === '/mailbox') {
    res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
    const rows = messages.map((m, idx) => `
      <tr style="border-bottom: 1px solid #e2e8f0; ${idx === 0 ? 'background-color: #f0fdf4;' : ''}">
        <td style="padding: 12px; font-size: 13px; color: #64748b;">${new Date(m.receivedAt).toLocaleTimeString()}</td>
        <td style="padding: 12px; font-weight: 600; color: #1e293b;">${escapeHtml(Array.isArray(m.to) ? m.to.join(', ') : m.to)}</td>
        <td style="padding: 12px; color: #334155;">${escapeHtml(m.subject)}</td>
        <td style="padding: 12px;">
          ${m.otp ? `<span style="display: inline-block; background-color: #0284c7; color: white; padding: 4px 10px; border-radius: 6px; font-weight: bold; font-family: monospace; letter-spacing: 2px;">${m.otp}</span>` : '<span style="color: #94a3b8;">None</span>'}
        </td>
        <td style="padding: 12px;">
          <details>
            <summary style="cursor: pointer; color: #2563eb; font-size: 13px;">View Message</summary>
            <pre style="background: #f8fafc; padding: 12px; border-radius: 6px; margin-top: 8px; font-size: 12px; white-space: pre-wrap; word-break: break-all; border: 1px solid #e2e8f0;">${escapeHtml(m.body)}</pre>
          </details>
        </td>
      </tr>
    `).join('');

    const html = `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8">
  <title>CIVNEXA — Local Test Mailbox (Port 8025)</title>
  <meta http-equiv="refresh" content="5">
  <style>
    body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif; background: #f8fafc; margin: 0; padding: 24px; color: #1e293b; }
    .container { max-width: 1000px; margin: 0 auto; background: white; border-radius: 12px; box-shadow: 0 4px 6px -1px rgba(0,0,0,0.1); border: 1px solid #e2e8f0; overflow: hidden; }
    .header { background: #0f172a; color: white; padding: 20px 24px; display: flex; justify-content: space-between; align-items: center; }
    .header h1 { margin: 0; font-size: 18px; font-weight: 700; letter-spacing: 0.5px; }
    .badge { background: #10b981; color: white; padding: 4px 10px; border-radius: 9999px; font-size: 12px; font-weight: 600; }
    .status-bar { background: #f1f5f9; padding: 12px 24px; font-size: 13px; color: #475569; display: flex; gap: 20px; border-bottom: 1px solid #e2e8f0; }
    table { width: 100%; border-collapse: collapse; text-align: left; }
    th { background: #f8fafc; padding: 12px; font-size: 12px; text-transform: uppercase; color: #64748b; letter-spacing: 0.5px; border-bottom: 2px solid #e2e8f0; }
    .empty { padding: 48px; text-align: center; color: #94a3b8; }
    .btn-clear { background: #ef4444; color: white; border: none; padding: 6px 12px; border-radius: 6px; cursor: pointer; font-size: 12px; font-weight: 600; }
    .btn-clear:hover { background: #dc2626; }
  </style>
</head>
<body>
  <div class="container">
    <div class="header">
      <div>
        <h1>CIVNEXA Institutional Test Mailbox</h1>
        <div style="font-size: 13px; color: #94a3b8; margin-top: 4px;">Local Development & QA Mail Testing Server</div>
      </div>
      <div>
        <span class="badge">SMTP LISTENING ON PORT ${SMTP_PORT}</span>
      </div>
    </div>
    <div class="status-bar">
      <div><strong>SMTP Port:</strong> ${SMTP_PORT}</div>
      <div><strong>Web / API Port:</strong> ${HTTP_PORT}</div>
      <div><strong>Total Messages:</strong> ${messages.length}</div>
      <div style="margin-left: auto;">
        <button class="btn-clear" onclick="fetch('/api/v1/messages', {method:'DELETE'}).then(()=>location.reload())">Clear Mailbox</button>
      </div>
    </div>
    <table>
      <thead>
        <tr>
          <th style="width: 100px;">Time</th>
          <th style="width: 220px;">Recipient</th>
          <th>Subject</th>
          <th style="width: 120px;">Verification OTP</th>
          <th style="width: 140px;">Details</th>
        </tr>
      </thead>
      <tbody>
        ${messages.length === 0 ? '<tr><td colspan="5" class="empty">No emails received yet. Dispatched emails from CIVNEXA will appear here in real-time. (Auto-refreshes every 5s)</td></tr>' : rows}
      </tbody>
    </table>
  </div>
</body>
</html>`;
    res.end(html);
    return;
  }

  res.writeHead(404, { 'Content-Type': 'application/json' });
  res.end(JSON.stringify({ error: 'Not found' }));
});

function escapeHtml(str) {
  if (!str) return '';
  return String(str)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#039;');
}

// Start listeners
smtpServer.listen(SMTP_PORT, HOST, () => {
  console.log(`[SMTP] Local test mail server listening on ${HOST}:${SMTP_PORT}`);
});

httpServer.listen(HTTP_PORT, HOST, () => {
  console.log(`[HTTP] Local mailbox dashboard & API listening on http://${HOST}:${HTTP_PORT}`);
});
