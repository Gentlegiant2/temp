# temp

Custom notification sounds and vibrations per app, with rules by name or word, cooldown, breaking through silent, reminders and schedules. Every push to `main` publishes an APK under Releases.

The app asks Android to mute notification alerts and plays them itself. Calls still ring normally.

## Notes for development

- The mute also blocks our own notification-type sound and vibration, so sounds are marked as ringtone and vibrations as alarm. With Do Not Disturb set to block calls, our sound is blocked too.
- It mutes only while its foreground service is running, since Android 17 drops audio from background apps without one.
- `targetSdk` is 36. Targeting 37 adds a stricter audio rule that a service started after reboot would not meet.
- "Remind me" uses exact alarms. With the screen off for a long time, Android may stretch short intervals.
- Push to a `check/*` branch to run unit tests and the emulator check without publishing.
