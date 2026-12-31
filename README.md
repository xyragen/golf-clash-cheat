# Golf Clash Autopilot

An Android app that plays your Golf Clash swing for you. It watches the screen through
MediaProjection, finds the shot controls on the captured frames and injects touches
through an AccessibilityService.

What it does on every full swing:

1. Waits for the orange Take Shot button.
2. Optional auto aim: drags the yellow and blue landing ring onto the red pin flag.
3. Taps Take Shot and waits for the pull view with the rainbow gauge.
4. Pulls the ball down into the cyan power ring and holds the finger there. If the ring
   is not visible, the fallback pull height is used.
5. If the ball is not aligned with the ring it moves the held finger onto the ring.
6. Tracks the white timing needle, predicts when it reaches the bullseye and lifts the
   finger at that moment. The release lead compensates for capture and input delay.

Putts and chips with the glowing line interface are not touched. The autopilot waits
until the next aim view with a Take Shot button appears.

## Requirements

- Phone: Samsung Galaxy S25 Edge (or any Android 13+ phone) in portrait orientation.
- No root.
- Install the APK from `dist/golfClashAutopilot.apk`, or build it (see below).
- Samsung Auto Blocker must be off, or the phone must allow installing unknown apps
  for the app you use to open the APK (Files, browser, adb).

## Setup

1. Install `dist/golfClashAutopilot.apk`:
   `adb install -r dist/golfClashAutopilot.apk` or copy it to the phone and open it.
2. Open Golf Clash Autopilot.
3. Tap "1. Allow display over other apps" and allow it. This is needed for the floating
   status pill.
4. Tap "2. Enable the accessibility service", find "Golf Clash Autopilot" under
   Installed apps (or Downloaded apps) and turn it on. This is what injects the touches.
5. Optional: tap "3. Allow notifications" so the foreground service notification shows.
6. Choose options if you want (see Tuning).
7. Tap "Start autopilot" and accept the screen capture dialog.
8. Switch to Golf Clash and start a match. When it is your turn the autopilot aims and
   shoots. A small floating pill shows the current state; tap it to pause or resume.
9. To stop, open the app and tap "Stop autopilot", or use the Stop action in the
   notification. Then disable the accessibility service again if you want.

If the game is already open when you tap Start autopilot, switch back to the game
through the recent apps screen. The game keeps running, the capture is started in the
foreground service.

## Tuning

All options are in the app, no restart of the capture is needed for the auto aim check
box, the sliders apply to the next gesture (restart the service to be sure):

- Auto aim (default on): drags the landing target onto the pin flag before taking the
  shot. It tries at most twice per shot, then takes the shot anyway. Turn it off to aim
  yourself; the autopilot still taps Take Shot and does the pull and release.
- Release lead (default +20 ms, range -50 to +100): positive values lift the finger
  earlier, negative values later. Increase it if the game shows an early/late shot
  pattern that goes one way, or if the phone is slow.
- Fallback pull height (default 21% of screen height, range 10 to 35): used only when
  the cyan power ring is not detected; lower it for shorter shots, raise it for longer
  ones.

## Build

Needs JDK 17 or newer and an Android SDK with platform 36 and build tools 36. Point
`local.properties` at the SDK (`sdk.dir=...`) or set `ANDROID_HOME`.

```
./gradlew assembleDebug        # APK in build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # JVM unit tests for the detectors, needle tracker and engine
```

The app uses only the Android framework (no AndroidX or Kotlin) and its own colour and
shape detectors (no OpenCV or ML libraries). Analysis runs on frames downscaled to
480 pixels wide, so a 1440 x 3120 screen costs about 100 KB per frame.

## Limitations

- Only full swing shots with the rainbow gauge are automated. Putts and any shot with
  the glowing line interface are left to you.
- Auto aim is a heuristic: it needs a clearly visible red pin flag with a pole. Wedges
  and shots where the pin is hidden, off screen or covered by widgets are taken without
  aiming.
- The detectors use the current colours and layout of the game. A game update that
  changes the gauge, the power ring, the needle or the button may require threshold
  changes in `Detectors`.
- The needle prediction is tuned for a steady sweep near the centre. It was checked on
  synthetic sine and linear needle motion with noise, not on live game frames.
- Using automation may violate the Golf Clash terms of service and can get your account
  banned. Use it at your own risk.

## Verified so far

- `./gradlew testDebugUnitTest`: 22 JVM tests pass. They cover the detectors on
  synthetic frames, the needle predictor and the engine state machine with fake gesture
  and scheduler ports.
- The detectors were also run against two real game screenshots (aim view and pull view)
  and found the Take Shot button, gauge, bullseye, anchor ball, pulled ball, power ring
  and needle at the expected positions.
- The project builds to a debug APK. It has not been run on a phone or against the live
  game yet, so the input timing, release lead and auto aim accuracy still need a try on
  the S25 Edge.
