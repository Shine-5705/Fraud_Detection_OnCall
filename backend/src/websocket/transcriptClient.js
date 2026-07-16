'use strict';

const { verifyToken } = require('../middleware/auth');

/**
 * Manages WebSocket connections from Android clients listening for live transcripts.
 * Clients connect to /transcript?token=<jwt>&callId=<callId>
 */
class TranscriptBroadcaster {
  constructor() {
    /** @type {Map<string, Set<import('ws').WebSocket>>} */
    this.subscribers = new Map();
  }

  addSubscriber(callId, ws) {
    if (!this.subscribers.has(callId)) {
      this.subscribers.set(callId, new Set());
    }
    this.subscribers.get(callId).add(ws);
  }

  removeSubscriber(callId, ws) {
    const set = this.subscribers.get(callId);
    if (set) {
      set.delete(ws);
      if (set.size === 0) {
        this.subscribers.delete(callId);
      }
    }
  }

  broadcast(callId, line) {
    const set = this.subscribers.get(callId);
    if (!set) return;

    const payload = JSON.stringify({
      type: 'transcript',
      data: {
        id: line.id,
        callId: line.callId,
        speaker: line.speaker,
        text: line.text,
        isFinal: line.isFinal,
        timestampMs: line.timestampMs,
      },
    });

    for (const ws of set) {
      if (ws.readyState === 1) {
        ws.send(payload);
      }
    }
  }

  handleConnection(ws, req) {
    const url = new URL(req.url, `http://${req.headers.host}`);
    const token = url.searchParams.get('token');
    const callId = url.searchParams.get('callId');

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

    this.addSubscriber(callId, ws);
    console.log(`[transcript-ws] Client subscribed to call ${callId}`);

    ws.send(JSON.stringify({ type: 'connected', callId }));

    ws.on('close', () => {
      this.removeSubscriber(callId, ws);
      console.log(`[transcript-ws] Client disconnected from call ${callId}`);
    });

    ws.on('error', () => {
      this.removeSubscriber(callId, ws);
    });
  }
}

module.exports = { TranscriptBroadcaster };
