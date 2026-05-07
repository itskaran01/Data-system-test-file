# SignalLock Mobile Prototype

This workspace now includes a stronger mobile-first prototype for guarded runtime software that:

- only allows use on simulated mobile data
- tracks up to 1 hour of active visible session time
- locks the build after the limit is reached
- requires a signed activation key to reactivate

## Main prototype files

- `index.html`: mobile app shell and screen templates
- `styles.css`: full mobile UI and visual system
- `app.js`: app state, session control, rendering, and activation-key validation
- `config.json`: JSON config for app behavior and onboarding content
- `manifest.json`: installable mobile web app metadata
- `generate-key.js`: Node.js activation-key generator for the JavaScript prototype
- `architecture.md`: architecture notes for the mobile prototype

## Run the mobile prototype

Because `app.js` loads `config.json`, serve this folder with a local static server.

This workspace includes a tiny server:

```powershell
C:\Users\karan\.cache\codex-runtimes\codex-primary-runtime\dependencies\node\bin\node.exe serve.js
```

Then open:

- `http://127.0.0.1:4173`

## Generate a JavaScript activation key

```powershell
C:\Users\karan\.cache\codex-runtimes\codex-primary-runtime\dependencies\node\bin\node.exe generate-key.js
```

Custom expiry:

```powershell
C:\Users\karan\.cache\codex-runtimes\codex-primary-runtime\dependencies\node\bin\node.exe generate-key.js --hours 12
```

## Python prototype

The older Python prototype is still available:

- `app.py`
- `generate_key.py`

Run it with:

```powershell
C:\Users\karan\.cache\codex-runtimes\codex-primary-runtime\dependencies\python\python.exe app.py
```

## Important note

This is a mobile-style prototype, not a hardened production app. The browser build keeps the signing secret client-side for demonstration purposes only. A real mobile build should move activation validation to a server or secure native layer and use actual cellular-network detection.

## Android project

There is now also a native Android project using Kotlin + Jetpack Compose in:

- `app/`
- `settings.gradle.kts`
- `build.gradle.kts`

See `ANDROID_BUILD.md` for APK build steps and current toolchain limits in this workspace.
