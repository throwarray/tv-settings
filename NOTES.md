# TV Settings: feature summary

Per-app control and hidden settings for Fire TV and Android TV, driven by a D-pad. Features marked * need
Shizuku running (see INSTALL.md).

## Apps
- **App list:** filter (all, user, system, active), sort (name, package, install date, updated, active, CPU, RAM,
  network use over the last week, frozen, debloat rank), and search.
- **App pane:** force stop (a protected app that refuses is killed instead), launch, clear cache, uninstall, app info.
  Details: time in front and running time. Permissions as switches; a permission and its app-op are one switch.
  Keyboard (for input-method apps): switch it on or off, and hide the on-screen keyboard when a physical keyboard is
  attached (global). Boost: mark an app to stop when boost runs.
- **Debloat:** lists from UAD-NG, cleanyourtv, or your own URL. Fetched only when you press play; shows when the list
  was last updated. Re-enable frozen apps turns every disabled app back on.

## Remote and system
- **Remap:** the built-in remapper, with double-press and hold timing. Home has off, auto, remap or accessibility
  handling, with intercept and redirect app/activity pairs. Recents uses the same pairs; set both to one activity to
  relaunch it when it's stuck offline.
- **Mouse:** off, auto, remap, or accessibility. Speed, press, drag and scroll.
- **On boot:** start an app and activity when the device boots.
- **On wake:** handled by off, auto, accessibility, or log only. Plays a static or degauss effect, or opens an app and
  activity, after an optional delay. Effects are translucent overlays by default.
- **Boost:** stops the apps you marked, trims the rest, optionally clears caches, and reports how many apps really
  stopped.

## Network, weather and location
- **Network:** OTA freeze, Wi-Fi, Bluetooth, MAC randomisation, ADB, wireless debugging, the VPN dot, private DNS,
  and a shell command runner.
- **Weather:** off until switched on. Current location, mock location, or custom latitude and longitude. Celsius or
  Fahrenheit. A widget shows the current reading, and refreshes only while on the home screen.
- **Location:** mock location (fed from the accessibility service, no notification), latitude and longitude, pick on
  map (the map runs in its own process), and copy of the current location.

## Privacy and display
- **Privacy:** Alexa and Prime switches, enforced: a choice is put back if something resets it.
- **Screensaver, appearance and sleep:** animation scales, font size, rotation, dark mode, screen-off and sleep
  timeouts, ambient timeout.

## Add/Remove
- **Install APK:** pick an APK from storage and install it.
- **Download APK:** download from a link or downloader code.
- **Debloat lists** and **re-enable frozen apps** (listed above).

## Logs and diagnostics
- A capped log (two files) with copy and clear, and a diagnostics box.

## What it needs
- **Shizuku:** writes global settings, starts the remap and pointer helpers, force-stops and kills apps, installs
  APKs, and reads app ops and usage. Without it those actions are disabled and say so.
- **Accessibility service:** key events, the cursor, redirects, the wake receiver, and the mock location feed. It stays
  enabled while any of these is on.
