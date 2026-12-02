# Research and provenance

## Inputs

The initial Tvstest revision `3dae3e7` contains project instructions only. The workspace and tracked history of the checked branches do not contain the original Android backup, metadata, bytecode inventory, nRF log, Samsung or OPPO bug reports, or a device-matched HCI trace. APK version 8.14.3 (339), the split makeup, and approximately 16 DEX files are owner-supplied research leads. `classes14.dex` has not been independently checked.

The priority dependency is the private App Manager archive `source.tar.gz.0`, expected SHA-256 `d76bc5871cb7dcafd4655f91a450ff6c238e779c914647cd79019e60a0baa022`. When available, verify with `sha256sum source.tar.gz.0` before listing or extracting it into a private working directory. Check the split APK signing identity and manifest before inspecting the DEX inventory, assets, native libraries and platform selection. Check research tools and archive handling in [research/README.md](../research/README.md).

## MotoLink comparison

MotoLink HEAD `a8ed26d` contains a Flutter implementation with RTR 200, RR 310, BLE discovery, connection retries, protocol codecs, and synthetic test vectors. The RTR 200 adapter identifies U399 and mentions U400. It configures service `5456534d-5647-5341-5342-454e544f5251` and characteristics `00005354-0000-1000-8000-00805f9b34fb` and `00005352-0000-1000-8000-00805f9b34fb`. The service UUID decodes as the ASCII bytes `TVSMVGSASBENTORQ`. The string is a naming clue. The adapter and the reported bug-report occurrence do not establish which hardware variant or model uses it. [MotoLink RTR 200 adapter](https://github.com/shanbiju/motolink/blob/a8ed26d/lib/adapters/tvs_rtr200_adapter.dart)

The BLE manager also contains broad characteristic-property fallback and a rider-name initialization path with retries. These code paths do not tie an actual successful handshake to TI05BL06 or to the exact 5500 service and characteristics. The inspected repository contains code and tests, with no matching HCI trace or owner test confirming these frames on this motorcycle. RTR Connect uses the exact profile reported for TI05BL06. [MotoLink BLE manager](https://github.com/shanbiju/motolink/blob/a8ed26d/lib/core/ble/ble_connection_manager.dart) · [MotoLink RTR 200 tests](https://github.com/shanbiju/motolink/blob/a8ed26d/test/protocol/rtr200_adapter_test.dart)

## Tool preparation

JADX 1.5.3, Apktool 2.12.1, Androguard 4.1.3, JDK 21, Android SDK 36 and ADB were installed and version-checked in the development workspace. No APK or capture analysis has been run.

## Pending original-app investigation

Trace platform selection through `U324HelperService`, `N112SendDataToCluster`, `N112ClusterDataReceiver`, `U507SendDataToCluster` and `U368EncryptDecryptDataUtils`. Resolve `initialize`, `sendInitialDataWithCluster`, `writeData`, `isValidFrame`, `encryptData` and the service/characteristic lookup functions against vehicle configuration and actual traffic. Track the phone status, time, rider and vehicle labels, cyclic messages, disconnect, and navigation functions from their call sites. Match telemetry parser methods to message identifiers and model selection before adding dashboard fields. The reported Jupiter configuration remains unclassified. Use exact UUIDs, anonymized ATT transactions and app/cluster behavior in the same session to corroborate static evidence.

Keep proprietary files and private logs out of Git. Publish evidence summaries and sanitized fixtures only. APK analysis and model-specific protocol findings remain pending until the underlying inputs can be inspected.
