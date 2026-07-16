'use strict';

const { v4: uuidv4 } = require('uuid');
const { createDeepgramConnection, sendAudio, closeConnection } = require('../services/deepgram');
const { saveTranscriptSegment, findCallById } = require('../db/database');

/**
 * Twilio track → speaker mapping:
 * - outbound_track = audio Twilio sends TO the call = app user's voice = "me"
 * - inbound_track  = audio Twilio receives FROM the other party = "caller"
 */
function trackToSpeaker(track) {
  if (track === 'outbound') return 'me';
  if (track === 'inbound') return 'caller';
  return 'unknown';
}

class MediaStreamSession {
  constructor(ws, callId, broadcastTranscript) {
    this.ws = ws;
    this.callId = callId;
    this.broadcastTranscript = broadcastTranscript;
    this.connections = new Map();
    this.streamSid = null;
    this.callSid = null;
  }

  handleMessage(raw) {
    let msg;
    try {
      msg = JSON.parse(raw);
    } catch {
      return;
    }

    switch (msg.event) {
      case 'connected':
        console.log(`[media-stream] Connected for call ${this.callId}`);
        break;

      case 'start':
        this.streamSid = msg.start?.streamSid;
        this.callSid = msg.start?.callSid;
        console.log(`[media-stream] Stream started: ${this.streamSid}, tracks: ${msg.start?.tracks?.join(', ')}`);
        this.initDeepgramForTracks(msg.start?.tracks || ['inbound', 'outbound']);
        break;

      case 'media':
        this.handleMedia(msg);
        break;

      case 'stop':
        console.log(`[media-stream] Stream stopped for call ${this.callId}`);
        this.cleanup();
        break;

      default:
        break;
    }
  }

  initDeepgramForTracks(tracks) {
    const speakers = new Set();
    for (const track of tracks) {
      const speaker = trackToSpeaker(track === 'inbound_track' ? 'inbound' : track === 'outbound_track' ? 'outbound' : track);
      if (speaker === 'unknown') continue;
      speakers.add(speaker);
    }

    if (speakers.size === 0) {
      speakers.add('me');
      speakers.add('caller');
    }

    for (const speaker of speakers) {
      if (this.connections.has(speaker)) continue;

      const connection = createDeepgramConnection(speaker, (segment) => {
        this.onTranscript(segment);
      });
      this.connections.set(speaker, connection);
    }
  }

  handleMedia(msg) {
    const track = msg.media?.track;
    const payload = msg.media?.payload;
    if (!track || !payload) return;

    const speaker = trackToSpeaker(track);
    const connection = this.connections.get(speaker);
    if (!connection) return;

    const audioBuffer = Buffer.from(payload, 'base64');
    sendAudio(connection, audioBuffer);
  }

  onTranscript(segment) {
    const line = {
      id: uuidv4(),
      callId: this.callId,
      speaker: segment.speaker,
      text: segment.text,
      isFinal: segment.isFinal,
      timestampMs: segment.timestampMs,
    };

    if (segment.isFinal) {
      saveTranscriptSegment({
        id: line.id,
        callId: this.callId,
        speaker: segment.speaker,
        text: segment.text,
        isFinal: true,
        timestampMs: segment.timestampMs,
      });
    }

    this.broadcastTranscript(this.callId, line);
  }

  cleanup() {
    for (const [, connection] of this.connections) {
      closeConnection(connection);
    }
    this.connections.clear();
  }
}

const activeSessions = new Map();

function handleMediaStreamConnection(ws, callId, broadcastTranscript) {
  const call = findCallById(callId);
  if (!call) {
    console.warn(`[media-stream] Unknown callId: ${callId}`);
    ws.close(4004, 'Unknown call');
    return;
  }

  const session = new MediaStreamSession(ws, callId, broadcastTranscript);
  activeSessions.set(callId, session);

  ws.on('message', (data) => session.handleMessage(data.toString()));
  ws.on('close', () => {
    session.cleanup();
    activeSessions.delete(callId);
  });
  ws.on('error', (err) => {
    console.error(`[media-stream] WebSocket error for call ${callId}:`, err.message);
    session.cleanup();
    activeSessions.delete(callId);
  });
}

module.exports = { handleMediaStreamConnection, trackToSpeaker };
