'use strict';

const twilio = require('twilio');

function twilioWebhookValidator(req, res, next) {
  const authToken = process.env.TWILIO_AUTH_TOKEN;
  if (!authToken) {
    return res.status(500).send('Twilio auth token not configured');
  }

  const signature = req.headers['x-twilio-signature'];
  if (!signature) {
    return res.status(403).send('Missing Twilio signature');
  }

  const baseUrl = process.env.BASE_URL;
  if (!baseUrl) {
    return res.status(500).send('BASE_URL not configured');
  }

  const url = `${baseUrl}${req.originalUrl}`;
  const params = req.method === 'POST' ? req.body : {};

  const isValid = twilio.validateRequest(authToken, signature, url, params);
  if (!isValid) {
    console.warn('[twilio] Rejected unsigned webhook request');
    return res.status(403).send('Invalid Twilio signature');
  }

  next();
}

module.exports = { twilioWebhookValidator };
