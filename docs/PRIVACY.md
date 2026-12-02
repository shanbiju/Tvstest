# Privacy and permissions

| Access | When and why |
| --- | --- |
| Android 12+ Nearby devices | Requested during scan or connect. Needed to find the cluster and create a GATT connection. |
| Android 10–11 precise location for BLE scan | Requested when starting a scan. Android uses this permission for nearby scan results on those releases. Enable the system Location switch if scans return no results. |
| Precise location for ride recording | Requested on the first manual GPS recording. While a ride is active, the location foreground service can continue with the screen off. |
| Android 13+ notifications | Optional setting for visible session notices. Android can show active foreground tasks in system controls even when notification access is denied. |

Rides are kept in app-local Room storage. Bluetooth selection and preferences use app-local DataStore. Android backup and device transfer exclude locally stored ride data and preferences. Diagnostic entries are stored in memory, with a 500-entry limit. Full device addresses are omitted from diagnostic exports, but raw payloads may still contain identifying information. Review exports before sharing. The Android document picker determines where exports are saved. App data deletion does not delete already exported copies.

RTR Connect uses no internet permission, account, analytics, contacts, text messages, call log or notification listener. Map search sends the entered destination to the chosen map app, whose own privacy and connectivity settings apply.
