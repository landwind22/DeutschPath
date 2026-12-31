# 0002. Remove the internet permission that ML Kit adds

- Status: accepted
- Date: 2026-12-31

## Context

The app is offline-first and its own manifest never asked for `INTERNET`. The ML Kit GenAI libraries merge the
permission in, together with a service that uploads usage events to Google. The installed app could therefore use the
network, although the architecture document said that it did not need to.

## Options

No other option is on record.

## Decision

Remove `INTERNET` and the `TransportBackendDiscovery` service in the app manifest with `tools:node="remove"`. Both have
to go together. With the service still registered, the uploader would try to connect and fail with a `SecurityException`.

## Consequences

- Android itself now stops the app from opening a network connection.
- Data can still leave the phone through Android: its cloud backup includes the database and the settings when the learner
  has it turned on, and the phone's default speech recognizer, a separate app, may use the network. The app asks that
  recognizer to stay offline, but cannot make it.
- Usage events from ML Kit are dropped.
- Gemini Nano models are downloaded by the AICore system service, not by the app, so on-device AI should keep working.
  This is not yet tested on a phone that has AICore. If it fails there, speech and tutoring fall back to TinyASR, the
  Android engines and the built-in grammar rules.
- A future feature that needs the network has to reverse this decision openly.

## Confirmation

The CI step "Check that the release app cannot use the network" reads the permissions of the built release APK and fails
when `INTERNET` is among them.
