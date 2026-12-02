# Private research inputs

Store the backup and raw diagnostics outside the repository. Files under this directory are ignored as a secondary precaution.

Expected inputs include `source.tar.gz.0`, `meta_v5.am.json`, `info_v5.am.json`, `checksums.txt`, `misc.am.tsv`, `icon.png`, the bytecode inventory, nRF Connect session and the Samsung and OPPO bug reports. Prefer a short sanitized app/cluster ATT transcript to a full bug report.

Use upstream releases of [JADX](https://github.com/skylot/jadx), [Apktool](https://apktool.org/), [Androguard](https://androguard.readthedocs.io/), Android build-tools (`apkanalyzer`, `apksigner`), and [Wireshark](https://www.wireshark.org/) as needed. Document tool versions and source APK digest with each finding. The APK, extracted files, decompiled method bodies and raw diagnostic captures belong in a private workspace.
