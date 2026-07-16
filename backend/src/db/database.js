'use strict';

const fs = require('fs');
const path = require('path');
const { encrypt, decrypt } = require('../utils/encryption');

const DATA_DIR = path.join(__dirname, '../../data');
const STORE_PATH = path.join(DATA_DIR, 'store.json');

const EMPTY_STORE = () => ({
  users: [],
  calls: [],
  transcript_segments: [],
});

function ensureDataDir() {
  if (!fs.existsSync(DATA_DIR)) {
    fs.mkdirSync(DATA_DIR, { recursive: true });
  }
}

function loadStore() {
  ensureDataDir();
  if (!fs.existsSync(STORE_PATH)) {
    const store = EMPTY_STORE();
    saveStore(store);
    return store;
  }
  try {
    return JSON.parse(fs.readFileSync(STORE_PATH, 'utf8'));
  } catch {
    const store = EMPTY_STORE();
    saveStore(store);
    return store;
  }
}

function saveStore(store) {
  ensureDataDir();
  fs.writeFileSync(STORE_PATH, JSON.stringify(store, null, 2), 'utf8');
}

function nowIso() {
  return new Date().toISOString();
}

function getDb() {
  return loadStore();
}

function createUser(id, deviceId, identity) {
  const store = loadStore();
  if (store.users.some((u) => u.device_id === deviceId)) return;
  store.users.push({
    id,
    device_id: deviceId,
    identity,
    created_at: nowIso(),
  });
  saveStore(store);
}

function findUserByDeviceId(deviceId) {
  return loadStore().users.find((u) => u.device_id === deviceId) || null;
}

function findUserById(id) {
  return loadStore().users.find((u) => u.id === id) || null;
}

function createCall({ id, userId, twilioCallSid, direction, remoteNumber, consentMode }) {
  const store = loadStore();
  store.calls.push({
    id,
    user_id: userId,
    twilio_call_sid: twilioCallSid || null,
    direction,
    remote_number_enc: encrypt(remoteNumber),
    started_at: nowIso(),
    ended_at: null,
    duration_seconds: 0,
    consent_mode: consentMode,
  });
  saveStore(store);
}

function findCallByTwilioSid(twilioCallSid) {
  return loadStore().calls.find((c) => c.twilio_call_sid === twilioCallSid) || null;
}

function findCallById(callId) {
  const row = loadStore().calls.find((c) => c.id === callId);
  if (!row) return null;
  return {
    ...row,
    remote_number: decrypt(row.remote_number_enc),
  };
}

function endCall(twilioCallSid, durationSeconds) {
  const store = loadStore();
  const call = store.calls.find((c) => c.twilio_call_sid === twilioCallSid);
  if (call) {
    call.ended_at = nowIso();
    call.duration_seconds = durationSeconds;
    saveStore(store);
  }
}

function saveTranscriptSegment({ id, callId, speaker, text, isFinal, timestampMs }) {
  const store = loadStore();
  store.transcript_segments.push({
    id,
    call_id: callId,
    speaker,
    text_enc: encrypt(text),
    is_final: isFinal ? 1 : 0,
    timestamp_ms: timestampMs,
    created_at: nowIso(),
  });
  saveStore(store);
}

function getCallsForUser(userId) {
  return loadStore()
    .calls.filter((c) => c.user_id === userId)
    .sort((a, b) => new Date(b.started_at) - new Date(a.started_at))
    .map((row) => ({
      ...row,
      remote_number: decrypt(row.remote_number_enc),
    }));
}

function getTranscriptForCall(callId) {
  return loadStore()
    .transcript_segments.filter((s) => s.call_id === callId)
    .sort((a, b) => a.timestamp_ms - b.timestamp_ms)
    .map((row) => ({
      id: row.id,
      speaker: row.speaker,
      text: decrypt(row.text_enc),
      is_final: row.is_final === 1,
      timestamp_ms: row.timestamp_ms,
    }));
}

function deleteAllDataForUser(userId) {
  const store = loadStore();
  const callIds = new Set(store.calls.filter((c) => c.user_id === userId).map((c) => c.id));
  store.transcript_segments = store.transcript_segments.filter((s) => !callIds.has(s.call_id));
  store.calls = store.calls.filter((c) => c.user_id !== userId);
  saveStore(store);
}

function deleteExpiredCalls(retentionDays) {
  const store = loadStore();
  const cutoff = Date.now() - retentionDays * 24 * 60 * 60 * 1000;
  const expiredIds = store.calls
    .filter((c) => new Date(c.started_at).getTime() < cutoff)
    .map((c) => c.id);
  const expiredSet = new Set(expiredIds);
  store.transcript_segments = store.transcript_segments.filter((s) => !expiredSet.has(s.call_id));
  store.calls = store.calls.filter((c) => !expiredSet.has(c.id));
  saveStore(store);
  return expiredIds.length;
}

function findUserByIdentity(identity) {
  return loadStore().users.find((u) => u.identity === identity) || null;
}

function findFirstUser() {
  const users = loadStore().users;
  return users.length > 0 ? users[0] : null;
}

function updateCallTwilioSid(callId, twilioCallSid) {
  const store = loadStore();
  const call = store.calls.find((c) => c.id === callId);
  if (call) {
    call.twilio_call_sid = twilioCallSid;
    saveStore(store);
  }
}

module.exports = {
  getDb,
  createUser,
  findUserByDeviceId,
  findUserById,
  findUserByIdentity,
  findFirstUser,
  updateCallTwilioSid,
  createCall,
  findCallByTwilioSid,
  findCallById,
  endCall,
  saveTranscriptSegment,
  getCallsForUser,
  getTranscriptForCall,
  deleteAllDataForUser,
  deleteExpiredCalls,
};
