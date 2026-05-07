# SignalLock Mobile Prototype Architecture

## Product shape

This prototype is designed as a modern mobile web app that behaves like a native product concept:

- mobile-first single-screen shell
- focused onboarding flow
- session dashboard for timed usage
- locked state for forced reactivation
- bottom sheet for runtime controls and activation

## Frontend architecture

The JavaScript is organized into lightweight layers inside `app.js`:

- config loader
  loads `config.json` and merges it with safe defaults

- persistent state
  stores runtime values in `localStorage`

- session controller
  starts, pauses, restores, and expires protected sessions

- security service
  validates signed activation keys using Web Crypto HMAC

- screen renderer
  swaps between onboarding, dashboard, and locked screens using HTML templates

## Runtime rules

1. The session can start only if mobile data mode is enabled.
2. Only visible active time is counted.
3. At `3600` seconds of total use, the build enters locked mode.
4. A valid signed key resets the locked build into a fresh usable state.

## Why this is a better mobile prototype

- It feels like an app, not a debug form.
- The state model is separated from the visual layer.
- The flow matches real product behavior: onboard, use, lock, recover.
- `manifest.json` makes it ready for PWA-style installation experiments.

## Production upgrade path

If you want a real mobile app next, this prototype can map cleanly to:

- React Native + Expo for cross-platform
- Kotlin + Jetpack Compose for Android-first
- server-issued activation tokens instead of client-side secrets
- native network detection for actual cellular-only enforcement
