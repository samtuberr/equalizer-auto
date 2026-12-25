# Auto EQ

Android app (9+) that notices when a call, Spotify or any other audio starts, and switches the
system equalizer to the curve you set for it. No root needed.

## Build

Needs JDK 17+ and the Android SDK (platform 37.2, build-tools 36). Put `sdk.dir=/path/to/Sdk` in
`local.properties`, then:

    ./gradlew assembleDebug testDebugUnitTest lintDebug

The APK lands in `app/build/outputs/apk/debug/app-debug.apk`.

## How it works

| Trigger | Source | Permission |
| --- | --- | --- |
| Call (cellular or in-app) | `AudioManager` mode | none |
| Spotify | active media sessions | notification access |
| Any audio | `AudioPlaybackCallback` | none |

`Selection.kt` picks the context (call, then Spotify, then other), `EqService.kt` watches the
triggers, and `EqEffect.kt` drives `DynamicsProcessing`, or `Equalizer` where that is missing.

## Limits

- **Call voices:** cellular call audio normally bypasses the mixer that apps can reach, so the call
  curve usually will not change the caller's voice. The switch itself still happens.
- **Whole-output mode** uses audio session 0, which Android has deprecated; some phones ignore or
  refuse it. Per-app mode is the alternative, for players that announce their audio session.
