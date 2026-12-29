# AirCursor
# AirCursor

AirCursor is an Android hand-gesture controller using MediaPipe Hand Landmarker and CameraX.

## Build

Requires JDK 17 or newer and Android SDK 35.

```bash
./gradlew assembleDebug
```

The APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Run

1. Install the APK on a physical Android device.
2. Grant camera permission.
3. Enable the AirCursor accessibility service.
4. Start the gesture controller from the app.