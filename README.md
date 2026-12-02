# RTR Connect

RTR Connect is an independent Android app for investigating Bluetooth interoperability with the 2023 TVS Apache RTR 200 4V SmartXonnect cluster. It also records rides locally using phone GPS. Android 10 or newer is required.

## Install and try it

1. Download `rtr-connect-debug` from a successful [Android debug build](https://github.com/shanbiju/Tvstest/actions/workflows/android-build.yml) and extract the APK, or [build locally](docs/BUILD.md).
2. Install the debug APK on Android. Alternatively, with USB debugging enabled, run `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
3. With the motorcycle stationary and ignition on, disconnect the original app and open **Bluetooth → Scan for TI05BL06**. Select the motorcycle and watch the diagnostic events.
4. For road use, set up recording or your map app before moving. Phone GPS rides work independently of the motorcycle connection.

The first release is a **passive diagnostic build**. A connected BLE transport can read the status characteristic and display raw bytes independently of the application handshake. Production dashboard fields show unavailable readings. Activate the labelled demo in Settings to preview the cockpit.

- [Feature compatibility](docs/FEATURES.md)
- [GATT observations and protocol status](docs/PROTOCOL.md)
- [APK research and MotoLink comparison](docs/RESEARCH.md)
- [Stationary hardware test and HCI capture](docs/HARDWARE_TESTING.md)
- [Build and test instructions](docs/BUILD.md)
- [Permissions and privacy](docs/PRIVACY.md)
