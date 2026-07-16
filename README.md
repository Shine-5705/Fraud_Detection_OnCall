# Call Transcribe

Android app that monitors your **real cellular phone calls** and shows a **live transcript** — like Truecaller. Answer calls on your normal dialer; the app detects the call, records audio, and streams transcription in real time.

## How it works

```
Your phone (cellular call)
    │  You answer on native dialer
    │  App detects OFFHOOK via TelephonyManager
    │  Mic captures call audio → streams to backend
    ▼
Node.js Backend
    │  Deepgram nova-2-phonecall + diarization
    │  Labels speakers as Me / Caller
    ▼
Android App — live transcript UI
```

**No Twilio phone number required.** You keep your existing SIM number. The app runs in the background and activates when a call connects.

## What you need

### 1. Deepgram API key (required)
```bash
# backend/.env
DEEPGRAM_API_KEY=your_key_here
```

### 2. Backend running with public HTTPS URL
```bash
cd backend
cp .env.example .env
# Set DEEPGRAM_API_KEY, JWT_SECRET, ENCRYPTION_KEY, BASE_URL
npm install
npm start
```

Use ngrok for local dev:
```bash
ngrok http 3000
# Set BASE_URL=https://xxxx.ngrok-free.app
```

### 3. Android app configured
- Open `android/` in Android Studio
- `BACKEND_BASE_URL` is set in `app/build.gradle.kts` (update if ngrok URL changes)
- Build and install on a **physical device** (emulator cannot make real calls)

### 4. Permissions (granted in-app)
- **Microphone** — record call audio
- **Phone state** — detect when calls start/end
- **Call log** — identify caller number
- **Notifications** — alert you during active transcription

### 5. Recommended for best results
- **Enable speakerphone** during calls (many phones only capture your voice otherwise)
- **Disable battery optimization** for the app (Settings → Battery → unrestricted)
- Keep the app installed with monitoring enabled on the home screen

## Important limitations

| Limitation | Detail |
|-----------|--------|
| Dual-side audio | Android blocks apps from accessing both call legs directly. Mic + speakerphone is the practical workaround. |
| Speaker labels | Uses Deepgram diarization (less accurate than dual-track Twilio) |
| Some OEMs | Samsung, Xiaomi, etc. may block background mic during calls |
| Call recording laws | Configure one-party or all-party consent in the app before use |
| Twilio | No longer required for the primary flow |

## API Endpoints

| Method | Path | Description |
|--------|------|-------------|
| POST | `/auth/register` | Device registration → JWT |
| POST | `/calls/init` | Start a cellular call session |
| WS | `/device-audio` | Stream mic PCM audio from phone |
| WS | `/transcript` | Live transcript lines to app |

## Quick start

1. Set `DEEPGRAM_API_KEY` in `backend/.env`
2. Start backend + ngrok, update `BASE_URL`
3. Build Android app, install on phone
4. Complete consent screen, tap **Enable call monitoring**
5. Make or receive a call, answer normally, tap the notification to see live transcript

## License

Private — not for redistribution without authorization.
