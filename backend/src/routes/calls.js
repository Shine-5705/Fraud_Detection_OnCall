'use strict';

const { v4: uuidv4 } = require('uuid');
const { authMiddleware } = require('../middleware/auth');
const { createCall, findCallById } = require('../db/database');
const { transcribeWavBuffer } = require('../services/deepgramBatch');

const router = require('express').Router();

/**
 * POST /calls/init
 * Register a native cellular call session before audio streaming begins.
 */
router.post('/init', authMiddleware, (req, res) => {
  const { remoteNumber, direction, consentMode } = req.body;

  if (!remoteNumber) {
    return res.status(400).json({ error: 'remoteNumber is required' });
  }

  const callId = uuidv4();
  createCall({
    id: callId,
    userId: req.user.userId,
    twilioCallSid: null,
    direction: direction || 'inbound',
    remoteNumber,
    consentMode: consentMode || 'one_party',
  });

  res.json({ callId, direction: direction || 'inbound' });
});

async function transcribeRecordingHandler(req, res) {
  const { callId } = req.params;
  const call = findCallById(callId);

  if (!call) {
    return res.status(404).json({ error: 'Call not found' });
  }
  if (call.user_id !== req.user.userId) {
    return res.status(403).json({ error: 'Forbidden' });
  }
  if (!req.body || req.body.length < 44) {
    return res.status(400).json({ error: 'WAV body required' });
  }

  try {
    const segments = await transcribeWavBuffer(req.body, callId, call.direction || 'inbound');
    res.json({
      segments: segments.map((s) => ({
        id: s.id,
        speaker: s.speaker,
        text: s.text,
        is_final: s.isFinal,
        timestamp_ms: s.timestampMs,
      })),
    });
  } catch (err) {
    console.error(`[calls] transcribe-recording failed for ${callId}:`, err.message);
    res.status(500).json({ error: err.message });
  }
}

module.exports = router;
module.exports.transcribeRecordingHandler = transcribeRecordingHandler;
