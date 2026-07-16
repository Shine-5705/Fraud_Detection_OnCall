'use strict';

require('dotenv').config();

const http = require('http');
const express = require('express');
const cors = require('cors');
const { WebSocketServer } = require('ws');

const authRoutes = require('./routes/auth');
const voiceRoutes = require('./routes/voice');
const callsRoutes = require('./routes/calls');
const { transcribeRecordingHandler } = require('./routes/calls');
const { authMiddleware } = require('./middleware/auth');
const { handleMediaStreamConnection } = require('./websocket/mediaStream');
const { handleDeviceAudioConnection } = require('./websocket/deviceAudioStream');
const { TranscriptBroadcaster } = require('./websocket/transcriptClient');
const { verifyToken } = require('./middleware/auth');
const { deleteExpiredCalls } = require('./db/database');

const PORT = process.env.PORT || 3000;
const app = express();
const server = http.createServer(app);

const transcriptBroadcaster = new TranscriptBroadcaster();

app.use(cors());

app.post(
  '/calls/:callId/transcribe-recording',
  authMiddleware,
  express.raw({ type: ['audio/wav', 'application/octet-stream', 'audio/*', '*/*'], limit: '20mb' }),
  transcribeRecordingHandler,
);

app.use(express.urlencoded({ extended: false }));
app.use(express.json());

app.get('/health', (_req, res) => {
  res.json({ status: 'ok', service: 'call-transcribe-backend' });
});

app.use('/auth', authRoutes);
app.use('/voice', voiceRoutes);
app.use('/calls', callsRoutes);

const wss = new WebSocketServer({ noServer: true });

server.on('upgrade', (request, socket, head) => {
  const url = new URL(request.url, `http://${request.headers.host}`);

  if (url.pathname === '/media-stream') {
    wss.handleUpgrade(request, socket, head, (ws) => {
      const callId = url.searchParams.get('callId');
      if (!callId) {
        ws.close(4001, 'Missing callId');
        return;
      }
      handleMediaStreamConnection(ws, callId, (id, line) => {
        transcriptBroadcaster.broadcast(id, line);
      });
    });
  } else if (url.pathname === '/transcript') {
    wss.handleUpgrade(request, socket, head, (ws) => {
      transcriptBroadcaster.handleConnection(ws, request);
    });
  } else if (url.pathname === '/device-audio') {
    wss.handleUpgrade(request, socket, head, (ws) => {
      const token = url.searchParams.get('token');
      const callId = url.searchParams.get('callId');
      const direction = url.searchParams.get('direction') || 'inbound';

      if (!token || !callId) {
        ws.close(4001, 'Missing token or callId');
        return;
      }

      try {
        verifyToken(token);
      } catch {
        ws.close(4003, 'Invalid token');
        return;
      }

      handleDeviceAudioConnection(ws, callId, direction, (id, line) => {
        transcriptBroadcaster.broadcast(id, line);
      });
    });
  } else {
    socket.destroy();
  }
});

server.listen(PORT, () => {
  console.log(`[server] Call Transcribe backend listening on port ${PORT}`);
  console.log(`[server] BASE_URL: ${process.env.BASE_URL || '(not set — required for Twilio webhooks)'}`);

  if (!process.env.BASE_URL) {
    console.warn('[server] WARNING: Set BASE_URL to your public HTTPS URL for Twilio webhooks and Media Streams.');
  }

  setInterval(() => {
    try {
      const deleted = deleteExpiredCalls(90);
      if (deleted > 0) {
        console.log(`[cleanup] Deleted ${deleted} expired calls`);
      }
    } catch (err) {
      console.error('[cleanup] Error:', err.message);
    }
  }, 24 * 60 * 60 * 1000);
});

module.exports = { app, server };
