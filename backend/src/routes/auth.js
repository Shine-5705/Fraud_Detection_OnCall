'use strict';

const { v4: uuidv4 } = require('uuid');
const { signToken } = require('../middleware/auth');
const {
  createUser,
  findUserByDeviceId,
  findUserById,
  getCallsForUser,
  getTranscriptForCall,
  deleteAllDataForUser,
} = require('../db/database');

const router = require('express').Router();

/**
 * POST /auth/register
 *
 * Minimal device registration — issues an app-level JWT.
 * ⚠️  REPLACE with Firebase Auth / OAuth before shipping to real users.
 */
router.post('/register', (req, res) => {
  const { deviceId } = req.body;
  if (!deviceId || typeof deviceId !== 'string' || deviceId.length < 8) {
    return res.status(400).json({ error: 'deviceId is required (min 8 chars)' });
  }

  let user = findUserByDeviceId(deviceId);
  if (!user) {
    const id = uuidv4();
    const identity = `user_${id.replace(/-/g, '').slice(0, 12)}`;
    createUser(id, deviceId, identity);
    user = findUserByDeviceId(deviceId);
  }

  const token = signToken({ userId: user.id, identity: user.identity });

  res.json({
    token,
    userId: user.id,
    identity: user.identity,
    warning: 'This is placeholder auth. Replace with Firebase Auth/OAuth before production.',
  });
});

router.get('/me', require('../middleware/auth').authMiddleware, (req, res) => {
  const user = findUserById(req.user.userId);
  if (!user) return res.status(404).json({ error: 'User not found' });
  res.json({ userId: user.id, identity: user.identity });
});

router.get('/calls', require('../middleware/auth').authMiddleware, (req, res) => {
  const calls = getCallsForUser(req.user.userId);
  res.json({ calls });
});

router.get('/calls/:callId/transcript', require('../middleware/auth').authMiddleware, (req, res) => {
  const segments = getTranscriptForCall(req.params.callId);
  res.json({ segments });
});

router.delete('/data', require('../middleware/auth').authMiddleware, (req, res) => {
  deleteAllDataForUser(req.user.userId);
  res.json({ success: true, message: 'All call data deleted' });
});

module.exports = router;
