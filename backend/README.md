# Call Transcribe Backend

Node.js/Express service that bridges Twilio Media Streams to Deepgram real-time transcription.

## Environment Variables

Copy `.env.example` to `.env` and configure:

| Variable | Description |
|----------|-------------|
| `BASE_URL` | Public HTTPS URL (e.g. `https://api.example.com`) |
| `JWT_SECRET` | App-level JWT signing key |
| `ENCRYPTION_KEY` | 64-char hex string for AES-256-GCM at-rest encryption |
| `TWILIO_*` | Account SID, auth token, API key, TwiML app SID, phone number |
| `DEEPGRAM_API_KEY` | Deepgram API key |

## WebSocket Endpoints

### `/media-stream?callId=<id>`
Receives Twilio Media Streams (mulaw/8kHz). Demuxes inbound/outbound tracks to separate Deepgram connections.

### `/transcript?token=<jwt>&callId=<id>`
Android clients subscribe here for live transcript lines tagged `me` or `caller`.

## Track → Speaker Mapping

| Twilio Track | Speaker Label | Meaning |
|-------------|---------------|---------|
| `outbound` | `me` | Audio Twilio sends to the call (app user) |
| `inbound` | `caller` | Audio Twilio receives from the other party |

## Development

```bash
npm install
npm run dev   # with --watch
```

Use ngrok for Twilio webhook testing:

```bash
ngrok http 3000
```

Update `BASE_URL` in `.env` to the ngrok HTTPS URL.
