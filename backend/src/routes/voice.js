'use strict';

const { v4: uuidv4 } = require('uuid');
const { authMiddleware } = require('../middleware/auth');
const { twilioWebhookValidator } = require('../middleware/twilioValidation');
const { createVoiceAccessToken, outgoingTwiml, incomingTwiml } = require('../services/twilio');
const {
  createCall,
  findCallByTwilioSid,
  endCall,
  findUserById,
  findCallById,
  updateCallTwilioSid,
  findFirstUser,
  findUserByIdentity,
} = require('../db/database');

const router = require('express').Router();

/**
 * GET /voice/token
 * Issues a short-lived Twilio Voice Access Token for the authenticated user.
 */
router.get('/token', authMiddleware, (req, res) => {
  const user = findUserById(req.user.userId);
  if (!user) {
    return res.status(404).json({ error: 'User not found' });
  }

  try {
    const accessToken = createVoiceAccessToken(user.identity);
    res.json({
      token: accessToken,
      identity: user.identity,
      expiresIn: 3600,
    });
  } catch (err) {
    console.error('[voice/token]', err.message);
    res.status(500).json({ error: 'Failed to generate voice token' });
  }
});

/**
 * POST /voice/outgoing
 * Twilio TwiML webhook for outbound calls placed from the Android app.
 */
router.post('/outgoing', twilioWebhookValidator, (req, res) => {
  const to = req.body.To || req.body.to;
  const callSid = req.body.CallSid;
  const consentMode = req.body.consentMode || req.query.consentMode || 'one_party';
  const callId = req.body.callId || uuidv4();

  if (!to) {
    res.type('text/xml');
    return res.send('<Response><Say>Invalid destination number.</Say></Response>');
  }

  const existing = findCallById(callId);
  if (existing && callSid) {
    updateCallTwilioSid(callId, callSid);
  }

  res.type('text/xml');
  res.send(outgoingTwiml(to, callId, consentMode));
});

/**
 * POST /voice/incoming
 * Twilio TwiML webhook for inbound calls to the user's Twilio number.
 */
router.post('/incoming', twilioWebhookValidator, (req, res) => {
  const callSid = req.body.CallSid;
  const from = req.body.From || '';
  const to = req.body.To || '';
  const consentMode = req.body.consentMode || req.query.consentMode || 'one_party';

  const callId = uuidv4();

  const identity = req.query.identity || req.body.identity;
  let clientIdentity = identity;

  if (!clientIdentity) {
    clientIdentity = findFirstUser()?.identity;
  }

  if (clientIdentity) {
    const user = findUserByIdentity(clientIdentity);

    if (user) {
      createCall({
        id: callId,
        userId: user.id,
        twilioCallSid: callSid,
        direction: 'inbound',
        remoteNumber: from,
        consentMode,
      });
    }
  }

  if (!clientIdentity) {
    res.type('text/xml');
    return res.send('<Response><Say>No registered user available.</Say></Response>');
  }

  res.type('text/xml');
  res.send(incomingTwiml(clientIdentity, callId, consentMode));
});

/**
 * POST /voice/status
 * Call status callback — updates call duration on completion.
 */
router.post('/status', twilioWebhookValidator, (req, res) => {
  const callSid = req.body.CallSid;
  const callStatus = req.body.CallStatus;
  const duration = parseInt(req.body.CallDuration || '0', 10);

  if (callStatus === 'completed' || callStatus === 'busy' || callStatus === 'no-answer' || callStatus === 'failed') {
    const call = findCallByTwilioSid(callSid);
    if (call) {
      endCall(callSid, duration);
    }
  }

  res.sendStatus(200);
});

router.post('/recording-status', twilioWebhookValidator, (_req, res) => {
  res.sendStatus(200);
});

/**
 * POST /voice/call-init
 * Called by the Android app before placing a call to register call metadata.
 */
router.post('/call-init', authMiddleware, (req, res) => {
  const { remoteNumber, direction, consentMode } = req.body;
  if (!remoteNumber) {
    return res.status(400).json({ error: 'remoteNumber is required' });
  }

  const callId = uuidv4();
  createCall({
    id: callId,
    userId: req.user.userId,
    twilioCallSid: null,
    direction: direction || 'outbound',
    remoteNumber,
    consentMode: consentMode || 'one_party',
  });

  res.json({ callId });
});

module.exports = router;
