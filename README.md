# House Stereo 3.0

Android Bluetooth four-channel speaker relay controller, with an independently connected LC Technology single-channel relay for system power.

- The four-channel BLE connection and toggle behavior are unchanged; its connection button is labeled **Connect to JDY-31-SPP**.
- System relay: pair the LC Technology Bluetooth Classic serial relay in Android settings. Tap **Connect DSD Tech** and choose the relay from the paired Bluetooth devices list. The app does not perform a BLE scan, automatically select a device, or require renaming it.
- Tap System On or System Off to send raw hex bytes A0 01 01 A2 or A0 01 00 A1 respectively. No commands are sent merely by connecting.
- Command delivery is not physical relay-state feedback. Verify actual relay operation.
