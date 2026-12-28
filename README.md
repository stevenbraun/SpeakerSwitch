# Speaker Switch 3.0

Android Bluetooth four-channel speaker relay controller, with an independently connected LC Technology single-channel relay for House Speakers.

- The four-channel DSD TECH connection and its toggle behavior are unchanged.
- House Speakers: pair a Bluetooth Classic serial relay in Android settings first, then select **Connect single-channel relay** > **Paired Bluetooth serial device**. For a compatible BLE module select **Scan for BLE relay** (FFE0/FFE1 UART).
- Select the single-channel relay, not the four-channel relay. Tap Relay ON or Relay OFF to send raw hex bytes A0 01 01 A2 or A0 01 00 A1 respectively. No commands are sent merely by connecting.
- Command delivery is not physical relay-state feedback. Verify the actual relay operation.
- The previous Wi-Fi outlet settings are cleared on upgrade; no IP, Tuya key, cloud access, or Wi-Fi is required.
