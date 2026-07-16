'use strict';

const { createClient, LiveTranscriptionEvents } = require('@deepgram/sdk');

const DEEPGRAM_OPTIONS = {
  model: 'nova-2-phonecall',
  encoding: 'mulaw',
  sample_rate: 8000,
  channels: 1,
  interim_results: true,
  punctuate: true,
  smart_format: true,
};

function createDeepgramConnection(speaker, onTranscript) {
  const apiKey = process.env.DEEPGRAM_API_KEY;
  if (!apiKey) {
    throw new Error('DEEPGRAM_API_KEY not configured');
  }

  const deepgram = createClient(apiKey);
  const connection = deepgram.listen.live(DEEPGRAM_OPTIONS);

  connection.on(LiveTranscriptionEvents.Open, () => {
    console.log(`[deepgram] Connection opened for speaker: ${speaker}`);
  });

  connection.on(LiveTranscriptionEvents.Transcript, (data) => {
    const transcript = data.channel?.alternatives?.[0]?.transcript;
    if (!transcript || transcript.trim().length === 0) return;

    const isFinal = data.is_final === true;
    const timestampMs = Math.round((data.start || 0) * 1000);

    onTranscript({
      speaker,
      text: transcript.trim(),
      isFinal,
      timestampMs,
    });
  });

  connection.on(LiveTranscriptionEvents.Error, (err) => {
    console.error(`[deepgram] Error for ${speaker}:`, err.message || err);
  });

  connection.on(LiveTranscriptionEvents.Close, () => {
    console.log(`[deepgram] Connection closed for speaker: ${speaker}`);
  });

  return connection;
}

function sendAudio(connection, mulawBuffer) {
  if (connection.getReadyState() === 1) {
    connection.send(mulawBuffer);
  }
}

function closeConnection(connection) {
  if (connection) {
    try {
      connection.requestClose();
    } catch {
      // already closed
    }
  }
}

module.exports = { createDeepgramConnection, sendAudio, closeConnection, DEEPGRAM_OPTIONS };
