# Stationary hardware verification

## Passive RTR Connect test

1. Park the motorcycle and turn on the ignition. Disconnect TVS Connect or force-stop it in Android App info to prevent a competing connection. Close nRF Connect.
2. Install the debug APK on the Samsung Galaxy S10 Plus. Repeat independently on the OPPO F19 Pro. Record the phone’s Android release and build, cluster display status and test time.
3. Open RTR Connect and choose **Bluetooth → Scan for TI05BL06**. Grant Nearby devices access when prompted on Android 12+. On Android 10–11, allow precise location and enable the system Location switch.
4. Choose the entry for your cluster. If Android presents a system pairing prompt, follow the manufacturer’s instructions. An existing bond can be reused. If connection fails, note the exact GATT status and whether the retry succeeded.
5. Open the service inventory and confirm the 5500 service and its 5501–5504 characteristics. Check for `NOTIFY enabled`, `INDICATE enabled`, and a `Read` event. Record any difference between the 5504 value and the previously observed `00`.
6. Check that RSSI appears and the state reads **BLE connected · protocol unverified**. Wait 30 seconds and review **Raw packets**. The read response may be the only payload.
7. Test **Disconnect** with ignition on and verify it stays disconnected. Connect again, turn the ignition off briefly and note retry behavior, then turn it back on. Try the phone’s screen-off behavior while the cluster is connected.
8. Export the diagnostic log and raw packet view through the Android document picker. Review for identifiers and private bytes before sharing. Record whether Android presented pairing, whether a bond already existed, and any failure message.

If no device appears, confirm ignition, Bluetooth permissions and system Bluetooth state. Existing Android bonds can appear in the list even when the cluster is not currently advertising. For repeated status 133 or setup timeouts, close other cluster apps, let this connection close, and try again with the phone close to the cluster. Keep the bond unless there is clear evidence it needs to be rebuilt.

Verify ride recording separately by granting precise location, starting outdoors, waiting for a good fix, and stopping after a short walking test. Check that the saved summary identifies phone GPS, test CSV and GPX export, then test deletion with the test ride. Check automatic recording only after granting precise location.

## Official-app capture for protocol research

1. On Android enable Developer options by tapping **Build number** seven times. Search Developer options for **Bluetooth HCI snoop log** and enable it. Toggle Bluetooth off and on. Some builds expose filtered and full modes or require a reboot. Use the narrowest capture that retains ATT payloads for the test.
2. Disconnect other Bluetooth accessories and disable message/call forwarding for the initial test. Record the UTC start time. With the motorcycle stationary and RTR Connect closed, connect the original TVS Connect app, let its first dashboard load, wait 30 seconds, and disconnect. Record the times of each action, whether the link was already bonded, and whether the cluster showed a change.
3. Take a bug report immediately from Developer options or run `adb bugreport tvs-session.zip` from a trusted computer with USB debugging enabled. List ZIP entries for `btsnoop` or `btsnooz`. With older or OEM-specific builds the HCI trace may be a separate entry, embedded in the bug report text, filtered, or unavailable to apps. If embedded, use the Android Open Source Project’s `btsnooz.py` on the report text and open its output in Wireshark. Keep full bug reports private.
4. In Wireshark, isolate the motorcycle connection and filter to `btatt`. Use the service/characteristic discovery and handle associations to narrow the trace. Export a textual transcript with relative time, direction, ATT opcode, handle, mapped UUID and sanitized value. Preserve repeated traffic, ordering and lengths. Remove unrelated connections, MACs, pairing material, access tokens, personal strings, locations and private credentials. Replace redactions with a labelled length rather than substituting plausible packet bytes.
5. Turn off the snoop setting and USB debugging when finished. Share only the sanitized transcript and context through a private channel. Keep separate follow-up captures for navigation or display features so their transactions can be matched to one observed action.
