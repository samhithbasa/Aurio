# Aurio

A music player for Android, written in Kotlin with Jetpack Compose, with rooms where friends hear the same song at the same moment.

## Download
**[Download Aurio for Android](https://raw.githubusercontent.com/samhithbasa/Aurio/main/download/Aurio.apk)** (29 MB)

Open the downloaded file on your phone. Android may ask you to allow installing apps from your browser.

## What it does
- Search and play music, playlists, downloads and your own files
- **Listen Together**: rooms with chat and song requests, kept in time by a shared clock
- **Hey Melo**: hands-free voice control that listens on the phone itself
- Haptics that follow the beat, 8D and 16D sound, equalizer, lyrics and a sleep timer

## Parts
| Folder | What it is |
| --- | --- |
| `app/` | The Android app |
| `app/src/main/cpp/` | Sound processing in C++: 8D/16D and removing the phone's own music from the microphone |
| `server/` | Accounts, emails and rooms: Python (FastAPI) with MongoDB |

## Run the server
You need Python 3.11 or newer and a MongoDB database (MongoDB Atlas has a free one).

```
cd server
python -m venv .venv
.venv\Scripts\activate        # macOS/Linux: source .venv/bin/activate
pip install -r requirements.txt
copy .env.example .env        # macOS/Linux: cp .env.example .env, then fill it in
uvicorn app:app --port 8000
```

Tests: `python -m pytest -q` with `MONGODB_URI` pointing to a local test database.

### Put it online (Render, as an example)
The quick way: New > Blueprint, choose this repository, and Render fills everything in from `render.yaml`. By hand:
- Root directory `server`, build command `pip install -r requirements.txt`
- Start command `uvicorn app:app --host 0.0.0.0 --port $PORT --proxy-headers`
- Add the values from `.env.example` as environment variables
- Run **one** instance with one worker: who is in a room is kept in memory
- Render's free plan blocks normal mail ports, so use `BREVO_API_KEY` there

## Build the app
In `local.properties` (never committed):

```
AURIO_SERVER_URL=https://your-server.example.com
```

The Google sign-in client ID also goes there. Then open the project in Android Studio and run it, or `./gradlew :app:assembleDebug`. For a server on the same computer, the emulator reaches it at `http://10.0.2.2:8000` (debug builds only).

## Credits
The 8D and 16D sound uses ear measurements from the [MIT KEMAR HRTF set](https://sound.media.mit.edu/resources/KEMAR.html) by Bill Gardner and Keith Martin, MIT Media Lab.
