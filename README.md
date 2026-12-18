# GamePulse Meter 0.6

Experimental Android 11+ build. This package installs alongside GamePulse Hub. Stop older overlays before starting this one. Enable the edge and pull the strip inward. Settings has M, L and XL sizes. Stop HUD ends the overlay. The sidebar has no Android activity-launch shortcuts. Android may present its own permission UI.

## Optional FPS reader
Start a game via the launcher or choose its target in Library. Tap Connect FPS on Monitor. This requires an already running Shizuku service and explicit permission. Shizuku grants powerful system access. Only grant it to builds you trust. The app does not install or configure it. The optional service has a fixed read-only interface to SurfaceFlinger list and latency queries. It does not modify game files or device rendering. The selected game must have a matching SurfaceView layer with recent presentation timestamps. Unsupported games and firmware may show no data. Disconnect or stop HUD to end sampling.

The meter measures presented frames rather than simulation ticks. It discards invalid and stale timestamps. The rolling estimate uses available timestamps from the last two seconds, limited by the device history buffer. The 1% low is based on the mean of the slowest 1% of sampled intervals. It is not a full-session benchmark. Display Hz is shown separately. CPU and GPU percentages are Android 16+ headroom where supported. No sample readings are displayed.

## Toolbox
Volume controls affect media. Brightness and rotation require Android Modify system settings access, and automatic brightness can override a manual setting. Priority DND requires Do Not Disturb access. These settings may persist when the panel closes. The app does not request these grants automatically. Tools includes a 10-minute countdown, stopwatch and counter. Hold to reset. Visual affects the drawer. Audio controls media level only. No recording or microphone processing. Profiles change polling overhead only. No Internet permission.

## Build
Use Gradle 8.9, JDK 17 and Android SDK 35. Run gradle testDebugUnitTest assembleDebug. Includes Shizuku API 13.1.5 under MIT and embedded fonts with their license notices. Debug keys vary by environment. Test on a physical phone before relying on any measurements.
