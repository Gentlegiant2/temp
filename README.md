# temp

Custom notification sounds and vibrations per app. Every push to `main` publishes an APK under Releases.

The app asks Android to mute notification alerts and plays them itself. Calls still ring normally.

## Notes for development

- It mutes only while its foreground service is running, since Android 17 drops audio from background apps without one.
- `targetSdk` is 36. Targeting 37 adds a stricter audio rule that a service started after reboot would not meet.
- Push to a `check/*` branch to run the emulator check without publishing.
