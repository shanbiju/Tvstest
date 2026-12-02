# Feature compatibility

| Feature | Implementation | Verification |
| --- | --- | --- |
| Filtered BLE scan, bonded device discovery, selection and remembering | Available | Physical test pending |
| App-launch connection, bounded retry and manual disconnect | Available | Retry timing unit-tested. Android BLE behavior pending |
| GATT service inventory, 5501 notify, 5503 indicate, 5504 read | Available | Owner verified operations using nRF Connect. RTR Connect hardware test pending |
| Native BLE foreground session, RSSI, ATT MTU and UTC logs | Available | Physical test pending |
| Local diagnostic display and document export | Available | Physical test pending |
| Dashboard | Availability indicators and optional labelled demo | Cluster telemetry pending model-specific protocol |
| Navigation | Destination search delegated to an installed maps app | In-app routing and cluster navigation pending |
| Phone integration, time and rider details on cluster | Pending | Device-matched application protocol required |
| Local GPS rides, history, route, summary, CSV, GPX and deletion | Available | Summary and export unit-tested. Room route order and deletion passed on the Android 13 CI emulator. Physical GPS test pending |
| Optional auto-record | Starts on BLE connection while the app is visible and precise location has already been granted. Ends when the BLE session ends. | Physical test pending |
| Android versions | Minimum API 29, targets API 36 | Samsung Galaxy S10 Plus and OPPO F19 Pro installations pending |
