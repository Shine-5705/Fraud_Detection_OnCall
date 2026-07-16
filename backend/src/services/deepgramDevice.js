'use strict';

const { createClient, LiveTranscriptionEvents } = require('@deepgram/sdk');

const DEVICE_AUDIO_OPTIONS = {
  model: 'nova-2',
  language: 'en',
  encoding: 'linear16',
  sample_rate: 16000,
  channels: 1,
  interim_results: true,
  punctuate: true,
  smart_format: true,
  endpointing: 300,
  utterance_end_ms: 1000,
};

let utteranceCounter = 0;

function createSpeakerMapper(direction) {
  const map = new Map();

  return function toLabel(deepgramSpeaker) {
    if (deepgramSpeaker === undefined || deepgramSpeaker === null) {
      utteranceCounter += 1;
      if (direction === 'inbound') {
        return utteranceCounter % 2 === 1 ? 'caller' : 'me';
      }
      return utteranceCounter % 2 === 1 ? 'me' : 'caller';
    }
    if (!map.has(deepgramSpeaker)) {
      if (direction === 'inbound') {
        map.set(deepgramSpeaker, map.size === 0 ? 'caller' : 'me');
      } else {
        map.set(deepgramSpeaker, map.size === 0 ? 'me' : 'caller');
      }
    }
    return map.get(deepgramSpeaker);
  };
}

function createDeviceDeepgramConnection(direction, onTranscript, onOpen) {
  const apiKey = process.env.DEEPGRAM_API_KEY;
  if (!apiKey) {
    throw new Error('DEEPGRAM_API_KEY not configured');
  }

  utteranceCounter = 0;
  const mapSpeaker = createSpeakerMapper(direction);
  const deepgram = createClient(apiKey);
  const connection = deepgram.listen.live(DEVICE_AUDIO_OPTIONS);

  connection.on(LiveTranscriptionEvents.Open, () => {
    console.log(`[deepgram-device] Connection opened (${direction})`);
    if (onOpen) onOpen();
  });

  connection.on(LiveTranscriptionEvents.Transcript, (data) => {
    const alternative = data.channel?.alternatives?.[0];
    const transcript = alternative?.transcript;
    if (!transcript || transcript.trim().length === 0) return;

    const words = alternative?.words || [];
    const dgSpeaker = words.length > 0 ? words[0].speaker : undefined;
    const speaker = mapSpeaker(dgSpeaker);
    const isFinal = data.is_final === true || data.speech_final === true;

    console.log(`[deepgram-device] ${isFinal ? 'FINAL' : 'interim'} [${speaker}]: ${transcript.trim()}`);

    onTranscript({
      speaker,
      text: transcript.trim(),
      isFinal,
      timestampMs: Math.round((data.start || 0) * 1000),
    });
  });

  connection.on(LiveTranscriptionEvents.Error, (err) => {
    console.error('[deepgram-device] Error:', err.message || err);
  });

  connection.on(LiveTranscriptionEvents.Close, () => {
    console.log('[deepgram-device] Connection closed');
  });

  return connection;
}

function sendDeviceAudio(connection, pcmBuffer) {
  const state = connection.getReadyState();
  if (state === 1) {
    connection.send(pcmBuffer);
    return true;
  }
  return false;
}

function closeDeviceConnection(connection) {
  if (connection) {
    try {
      connection.requestClose();
    } catch {
      // already closed
    }
  }
}

module.exports = {
  createDeviceDeepgramConnection,
  sendDeviceAudio,
  closeDeviceConnection,
  DEVICE_AUDIO_OPTIONS,
};
