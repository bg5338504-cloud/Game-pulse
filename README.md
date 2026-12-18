# GamePulse 0.2
Landscape dashboard for Android 11+. Optional foreground HUD needs display-over-apps access. No network permission.
Live RAM estimates total minus available memory. Battery temperature uses whole degrees.
CPU, GPU and game FPS have no providers yet. Test high load switches all gauges to simulated data.
Check that the RAM graph updates, demo turns red and exiting clears demo history.
Tap Start HUD, grant overlay access and tap again. Drag to move. Tap to expand stopwatch, counter and media volume. Stop from panel, dashboard or notification. The HUD always reads real RAM and battery. Some games hide overlays.

Build with JDK 17, Android SDK 35 and Gradle 8.9 using gradle assembleDebug.
Download the debug artifact under Actions after a successful build. Debug keys can change between builds.
