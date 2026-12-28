# House Stereo 3.0

Android Bluetooth four-channel speaker relay controller, with an independently connected LC Technology single-channel relay for system power.

- The four-channel DSD TECH BLE connection and toggle behavior are unchanged.
- System relay: pair the LC Technology Bluetooth Classic serial relay in Android settings. Tap **Connect System Relay**; the app connects directly to a uniquely identified paired LC Technology device, with no BLE scan or selection dialog.
- If its displayed paired name is not LC Technology/LCTECH, rename that specific device in Android Bluetooth settings to **System Relay**. The explicit alias takes priority over other LC Technology devices; ambiguous matches never connect automatically.
- Tap System On or System Off to send raw hex bytes A0 01 01 A2 or A0 01 00 A1 respectively. No commands are sent merely by connecting.
- Command delivery is not physical relay-state feedback. Verify actual relay operation.
