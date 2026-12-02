# Apache RTR 200 4V SmartXonnect protocol

## Evidence

The device-specific observations in this document come from the owner’s prior nRF Connect session on TI05BL06. The build has no independent physical verification yet. The owner reported discovery, a bonded LE GATT connection, characteristic discovery, subscriptions and a successful read. Passive subscriptions did not produce proprietary payloads. Recorded parameters were LE 1M, 15 ms interval, zero peripheral latency and 2,000 ms supervision timeout. One connection parameter update returned HCI 0x1E and a later update succeeded.

## GATT inventory

| Service | UUID | Role |
| --- | --- | --- |
| Generic Access | `00001800-0000-1000-8000-00805f9b34fb` | Bluetooth standard |
| Device Information | `0000180a-0000-1000-8000-00805f9b34fb` | Bluetooth standard |
| Main observed service | `00005500-d102-11e1-9b23-000240198212` | SmartXonnect transport candidate |
| Additional service | `f000ffd0-0451-4000-b000-000000000000` | Possible TI firmware service. Inventory only. |

| Characteristic UUID | Observed properties | What RTR Connect does |
| --- | --- | --- |
| `00005501-d102-11e1-9b23-000240198212` | Notify | Enables notifications and logs received bytes |
| `00005502-d102-11e1-9b23-000240198212` | Write without response | Shows properties in inventory |
| `00005503-d102-11e1-9b23-000240198212` | Indicate, write | Enables indications and logs received bytes |
| `00005504-d102-11e1-9b23-000240198212` | Read | Reads and logs the result. Previous owner observation was `00`, meaning unknown. |

## Implemented ATT operations

| Operation | Direction and data | Code | Confidence and side effects |
| --- | --- | --- | --- |
| Enable 5501 notifications | Central writes `01 00` to CCCD `00002902-0000-1000-8000-00805f9b34fb` | `BluetoothTransport.subscribe` | Standard ATT operation. Owner observed success. Changes notification state for the client. |
| Enable 5503 indications | Central writes `02 00` to the same descriptor UUID on 5503 | `BluetoothTransport.subscribe` | Standard ATT operation. Owner observed success. Changes indication state for the client. The stack confirms indications. |
| Read 5504 | Central requests read, peripheral returns value | `BluetoothTransport.connect` | Owner observed a one-byte `00` response. Application meaning and side effects unknown. |

The app tries the owner-observed profile in order after service discovery. It waits for each Android callback before starting the next operation. Disconnect closes the GATT session. `00 00` is the standard CCCD disable value. Bonded discovery and Android’s system-managed pairing are supported. Exact pairing and bonding requirements for the application protocol remain unknown. The app starts with the default ATT MTU and reports any observed change. It uses automatic reconnect delays of 1, 2.5 and 5 seconds. An established transport resets that retry budget. Connect times out after 18 seconds and individual GATT operations after 8 seconds. These values are app behavior and have no implied cluster protocol meaning.

## Application protocol gaps

Initialization, authentication, periodic traffic and proprietary disconnect messages require evidence from this cluster and the official app. Packet headers, lengths, identifiers, byte order, field meanings and scaling, masks, checksums/CRCs, encryption, sequence counters, fragmentation, application acknowledgements and retry timing remain unresolved. There are no verified application commands or frame examples for TI05BL06. An ATT acknowledgement only confirms a transport operation.

The MotoLink adapter provides a separate research lead for display and telemetry frames. Its configured RTR 200 UUID set differs from TI05BL06. See [Research](RESEARCH.md).
