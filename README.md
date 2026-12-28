# House Stereo 3.0

Android Bluetooth four-channel speaker relay controller, with an independently connected LC Technology single-channel relay for system power.

- Pair the JDY-31-SPP Bluetooth Classic serial relay in Android Bluetooth settings first. Tap **Connect JDY-31-SPP**. After Nearby Devices permission is granted, the app finds the uniquely named paired device and opens its serial connection. No device selection or BLE scan is used for system power.
- Tap **Connect DSD Tech**. The app scans for the named four-channel BLE device, accepts a unique match, and checks its FFE0/FFE1 write service. No selection dialog is shown.
- The app remembers each device's address privately on the phone only after successful connection. A remembered DSD Tech address can be recognized immediately in the BLE scan even if the advertisement does not include its name. If a remembered address is absent, the app looks for a unique matching name. Device names are matched case-insensitively, ignoring spaces, dashes and punctuation.
- Connection buttons become Disconnect (or Disconnect System Relay). No relay command is sent just by connecting.
- System On / System Off send raw bytes A0 01 01 A2 / A0 01 00 A1. The room selector retains the four-channel commands and behavior.
- Command delivery is not physical relay-state feedback. Verify actual operation.
