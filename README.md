# GamePulse 0.4

Native Kotlin launcher for Android 11+. The HUD starts collapsed. Launch a game from the library or choose Enable edge. Hold a game card to launch without starting the HUD. If prompted, allow Display over other apps and return. The foreground overlay remains active across apps until stopped.

## Controls
Pull the thin lime strip inward by at least 30 dp. A tap does nothing. Move it vertically to reposition. Tap Hide or outside the drawer to collapse. Outside touches can also reach the underlying app. The panel uses half the usable landscape width, with a minimum width for compact screens. Change sides in Settings. The top clock tracks HUD uptime.

- Monitor shows Android 16+ CPU and GPU headroom estimates when supported. Headroom is spare capacity, not per-game utilization. Low values turn red. N/A indicates unsupported or temporarily unavailable data. RAM estimates device memory use. Temperature is the battery reading. RX measures device-wide download traffic. Display Hz is not game FPS.
- Performance samples about every 2 seconds with drawer animation off. Normal uses 1 second and animation. Battery Saver uses 5 seconds without animation. Sampling stops when collapsed or outside Monitor. Profiles do not control game FPS, resolution, processor clocks or Android power modes.
- Tools includes stopwatch, counter and media volume. Shortcuts leave the game for Android settings or local audio clip pitch playback. No microphone injection.
- Settings switches edges, recenters the strip, opens Android battery or sound settings and stops the service.

## Device checks
Verify both edges, tapping, dragging, rotation, gesture navigation, tool state after collapse, and stopping from the launcher. Some games or OS features can hide overlays. Verify over Home before checking a specific game. No root, internet, usage access, accessibility or microphone permission is requested.

## Build
Use JDK 17, SDK 35 and Gradle 8.9. Run gradle testDebugUnitTest assembleDebug. CI build keys may differ from local debug builds.
