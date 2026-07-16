'use strict';

const twilio = require('twilio');
const AccessToken = twilio.jwt.AccessToken;
const VoiceGrant = AccessToken.VoiceGrant;

function createVoiceAccessToken(identity) {
  const accountSid = process.env.TWILIO_ACCOUNT_SID;
  const apiKeySid = process.env.TWILIO_API_KEY_SID;
  const apiKeySecret = process.env.TWILIO_API_KEY_SECRET;
  const twimlAppSid = process.env.TWILIO_TWIML_APP_SID;
  const pushCredentialSid = process.env.TWILIO_PUSH_CREDENTIAL_SID;

  if (!accountSid || !apiKeySid || !apiKeySecret || !twimlAppSid) {
    throw new Error('Twilio credentials not fully configured');
  }

  const token = new AccessToken(accountSid, apiKeySid, apiKeySecret, {
    identity,
    ttl: 3600,
  });

  const voiceGrant = new VoiceGrant({
    outgoingApplicationSid: twimlAppSid,
    incomingAllow: true,
  });

  if (pushCredentialSid) {
    voiceGrant.pushCredentialSid = pushCredentialSid;
  }

  token.addGrant(voiceGrant);
  return token.toJwt();
}

function buildStreamUrl(callId) {
  const baseUrl = process.env.BASE_URL;
  const wsBase = baseUrl.replace(/^https:/, 'wss:').replace(/^http:/, 'ws:');
  return `${wsBase}/media-stream?callId=${encodeURIComponent(callId)}`;
}

function outgoingTwiml(toNumber, callId, consentMode) {
  const streamUrl = buildStreamUrl(callId);
  const dialNumber = toNumber.startsWith('+') ? toNumber : `+${toNumber}`;

  const response = new twilio.twiml.VoiceResponse();

  if (consentMode === 'all_party') {
    response.say(
      { voice: 'alice' },
      'This call is being recorded and transcribed for quality and record-keeping purposes.'
    );
  }

  const start = response.start();
  start.stream({
    url: streamUrl,
    track: 'both_tracks',
    name: `call-${callId}`,
  });

  const dial = response.dial({
    callerId: process.env.TWILIO_PHONE_NUMBER,
    record: 'record-from-answer-dual',
    recordingStatusCallback: `${process.env.BASE_URL}/voice/recording-status`,
    recordingStatusCallbackMethod: 'POST',
  });
  dial.number(dialNumber);

  return response.toString();
}

function incomingTwiml(clientIdentity, callId, consentMode) {
  const streamUrl = buildStreamUrl(callId);

  const response = new twilio.twiml.VoiceResponse();

  if (consentMode === 'all_party') {
    response.say(
      { voice: 'alice' },
      'This call is being recorded and transcribed for quality and record-keeping purposes.'
    );
  }

  const start = response.start();
  start.stream({
    url: streamUrl,
    track: 'both_tracks',
    name: `call-${callId}`,
  });

  const dial = response.dial({
    record: 'record-from-answer-dual',
    recordingStatusCallback: `${process.env.BASE_URL}/voice/recording-status`,
    recordingStatusCallbackMethod: 'POST',
  });
  dial.client(clientIdentity);

  return response.toString();
}

module.exports = {
  createVoiceAccessToken,
  outgoingTwiml,
  incomingTwiml,
  buildStreamUrl,
};
