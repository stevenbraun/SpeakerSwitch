# House Stereo 3.0

Android BLE controller for independently connected DSD Tech system power and four-channel speaker relays.

- Tap **Connect DSD Tech Power** to connect the system power relay at Bluetooth address `C8:47:81:06:E1:BF`. Grant Nearby Devices permission if prompted. The app finds this exact address via BLE and checks the FFE0/FFE1 write service. No classic Bluetooth pairing or device selection is needed.
- Tap **Connect DSD Tech Speaker** for the four-channel room relay. The scan excludes the reserved system relay address at all times, including when it is disconnected. The app remembers the room relay address after successful service discovery, or selects a unique DSD Tech name (ignoring case and punctuation).
- System On / System Off send the existing channel-one command bytes A0 01 01 A2 / A0 01 00 A1 using BLE GATT characteristic writes. Connecting the system relay does not send any power command.
- The room relay still runs four ON commands, pauses 500 ms, then sends four OFF commands after every successful connection. Normal Bedroom/Living Room switching resumes when initialization completes.
- Connection buttons disconnect the respective independent relay. Command delivery is not physical relay-state feedback; verify actual operation.
