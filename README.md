# GamePulse 0.3

A landscape Android 11+ game launcher written in Kotlin with native views.

## Open the gaming panel
Tap a game card or Open HUD. If prompted, select GamePulse in Display over other apps, grant permission and return. The launcher waits up to about three seconds for the overlay window to attach. Hold a game card to launch separately. Games started from other launchers require starting the HUD manually first.

The panel opens expanded. Tap its header or Minimize to collapse, tap GP or swipe it right to reopen. Drag to reposition. Use Stop HUD when done. The panel stays over other apps until stopped. No accessibility service, microphone, internet or root is needed.

## Verify on a phone
1. Verify status and navigation bars do not cover controls. Check landscape rotation and display cutout.
2. Deny permission once and check the option to continue without the HUD.
3. Grant access. Check the panel over Home and a game, drag it, collapse and expand, test stopwatch and volume, stop and reopen.
4. If visible on Home but missing in a specific game, that game or the OS may suppress overlays. Attachment does not guarantee visibility.
5. Test gauges is simulated. In device mode the graph shows estimated system RAM usage over up to 60 samples. RX is device-wide download speed. The rings show battery temperature, charge and Android thermal severity. Thermal status depends on device reporting. No live game FPS, CPU or GPU provider is included.
6. Voice FX adjusts local file playback only. DND, network, audio and display are system shortcuts.

## Build
Use JDK 17, Android SDK 35 and Gradle 8.9. Run gradle testDebugUnitTest assembleDebug. GitHub Actions builds may use a different debug certificate from locally signed APKs.
