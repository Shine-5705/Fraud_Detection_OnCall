'use strict';

const { v4: uuidv4 } = require('uuid');
const { createClient } = require('@deepgram/sdk');
const { saveTranscriptSegment } = require('../db/database');

function mapSpeaker(direction, index) {
  if (direction === 'inbound') {
    return index % 2 === 0 ? 'caller' : 'me';
  }
  return index % 2 === 0 ? 'me' : 'caller';
}

async function transcribeWavBuffer(wavBuffer, callId, direction = 'inbound') {
  const apiKey = process.env.DEEPGRAM_API_KEY;
  if (!apiKey) {
    throw new Error('DEEPGRAM_API_KEY not configured');
  }

  const deepgram = createClient(apiKey);
  const { result, error } = await deepgram.listen.prerecorded.transcribeFile(wavBuffer, {
    mimetype: 'audio/wav',
    model: 'nova-2',
    language: 'en',
    smart_format: true,
    punctuate: true,
    utterances: true,
  });

  if (error) {
    throw new Error(error.message || 'Deepgram transcription failed');
  }

  const segments = [];
  const utterances = result?.results?.utterances || [];

  if (utterances.length > 0) {
    utterances.forEach((utterance, index) => {
      const text = (utterance.transcript || '').trim();
      if (!text) return;
      segments.push({
        id: uuidv4(),
        callId,
        speaker: mapSpeaker(direction, index),
        text,
        isFinal: true,
        timestampMs: Math.round((utterance.start || 0) * 1000),
      });
    });
  } else {
    const text = result?.results?.channels?.[0]?.alternatives?.[0]?.transcript?.trim();
    if (text) {
      segments.push({
        id: uuidv4(),
        callId,
        speaker: direction === 'inbound' ? 'caller' : 'me',
        text,
        isFinal: true,
        timestampMs: 0,
      });
    }
  }

  for (const segment of segments) {
    saveTranscriptSegment(segment);
  }

  console.log(`[deepgram-batch] Transcribed call ${callId}: ${segments.length} segments`);
  return segments;
}

module.exports = { transcribeWavBuffer };
