# GamePulse 0.2
Landscape dashboard for Android 11+. Optional foreground HUD needs display-over-apps access. No network permission.
Live RAM estimates total minus available memory. Battery temperature uses whole degrees.
CPU, GPU and game FPS have no providers yet. Test high load switches all gauges to simulated data.
Check that the RAM graph updates, demo turns red and exiting clears demo history.
Tap Start HUD, grant overlay access and tap again. Drag to move. Tap to expand stopwatch, counter and media volume. Stop from panel, dashboard or notification. The HUD always reads real RAM and battery. Some games hide overlays.

Build with JDK 17, Android SDK 35 and Gradle 8.9 using gradle assembleDebug.
Download the debug artifact under Actions after a successful build. Debug keys can change between builds.

## Toolbox
Game library lists launcher entries classified as games by Android. Labels stay on device.
Display, sound, DND and network buttons open Android controls, where supported.
Thermal severity comes from Android. RX is total device receive throughput, not ping.
Test mode simulates the five gauges and RAM graph. Thermal status, RX and the HUD stay live.
Voice FX plays a file selected through Android's picker with adjustable pitch. No mic capture.
Native Kotlin views draw the dashboard. This revision does not need Compose.
The app has no game FPS provider, game audio injection, screen recording, global color filtering or game performance tuning.
