'use strict';

const { v4: uuidv4 } = require('uuid');
const {
  createDeviceDeepgramConnection,
  sendDeviceAudio,
  closeDeviceConnection,
} = require('../services/deepgramDevice');
const { saveTranscriptSegment, findCallById } = require('../db/database');

class DeviceAudioSession {
  constructor(ws, callId, direction, broadcastTranscript) {
    this.ws = ws;
    this.callId = callId;
    this.direction = direction;
    this.broadcastTranscript = broadcastTranscript;
    this.audioBuffer = [];
    this.dgReady = false;
    this.bytesReceived = 0;
    this.connection = createDeviceDeepgramConnection(
      direction,
      (segment) => this.onTranscript(segment),
      () => {
        this.dgReady = true;
        console.log(`[device-audio] Flushing ${this.audioBuffer.length} buffered chunks for ${callId}`);
        for (const buf of this.audioBuffer) {
          sendDeviceAudio(this.connection, buf);
        }
        this.audioBuffer = [];
      },
    );
  }

  handleMessage(raw, isBinary) {
    let buffer;
    if (isBinary) {
      buffer = raw;
    } else {
      let msg;
      try {
        msg = JSON.parse(raw.toString());
      } catch {
        return;
      }
      if (msg.event !== 'audio' || !msg.payload) return;
      buffer = Buffer.from(msg.payload, 'base64');
    }

    this.bytesReceived += buffer.length;
    if (this.bytesReceived % 32000 < buffer.length) {
      const rms = calcRms(buffer);
      console.log(
        `[device-audio] Received ${this.bytesReceived} bytes for call ${this.callId} (rms=${rms.toFixed(0)})`,
      );
      if (rms < 50 && this.bytesReceived > 64000) {
        console.warn(`[device-audio] Audio appears silent for call ${this.callId} — mic may be blocked during phone call`);
      }
    }

    if (this.dgReady && sendDeviceAudio(this.connection, buffer)) {
      return;
    }
    this.audioBuffer.push(buffer);
    if (this.audioBuffer.length > 200) {
      this.audioBuffer.shift();
    }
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
    console.log(`[device-audio] Session ended for ${this.callId}, total bytes: ${this.bytesReceived}`);
    setTimeout(() => {
      closeDeviceConnection(this.connection);
    }, 3000);
  }
}

const activeSessions = new Map();

function calcRms(buffer) {
  const sampleCount = Math.floor(buffer.length / 2);
  if (sampleCount === 0) return 0;
  let sum = 0;
  for (let i = 0; i < sampleCount; i++) {
    const sample = buffer.readInt16LE(i * 2);
    sum += sample * sample;
  }
  return Math.sqrt(sum / sampleCount);
}

function handleDeviceAudioConnection(ws, callId, direction, broadcastTranscript) {
  const call = findCallById(callId);
  if (!call) {
    console.warn(`[device-audio] Unknown callId: ${callId}`);
    ws.close(4004, 'Unknown call');
    return;
  }

  if (activeSessions.has(callId)) {
    console.log(`[device-audio] Replacing existing session for call ${callId}`);
    activeSessions.get(callId).cleanup();
  }

  const session = new DeviceAudioSession(ws, callId, direction, broadcastTranscript);
  activeSessions.set(callId, session);

  ws.on('message', (data, isBinary) => session.handleMessage(data, isBinary));
  ws.on('close', () => {
    session.cleanup();
    activeSessions.delete(callId);
  });
  ws.on('error', (err) => {
    console.error(`[device-audio] WebSocket error for call ${callId}:`, err.message);
    session.cleanup();
    activeSessions.delete(callId);
  });

  console.log(`[device-audio] Session started for call ${callId} (${direction})`);
}

module.exports = { handleDeviceAudioConnection };
