# Third-party notices

## Bundled libraries

The app bundles these unmodified prebuilt JAR files in `s10root/libs/`:

| File | Project | Copyright | License |
| --- | --- | --- | --- |
| `api-13.1.5.jar`, `provider-13.1.5.jar`, `aidl-13.1.5.jar`, `shared-13.1.5.jar` | [Shizuku-API](https://github.com/RikkaApps/Shizuku-API) by RikkaApps | Copyright (c) 2021 RikkaW | [MIT License](LICENSES/Shizuku-API-MIT.txt) |
| `androidx-annotation-1.3.0.jar` | [AndroidX Annotation](https://developer.android.com/jetpack/androidx/releases/annotation) by the Android Open Source Project | Copyright The Android Open Source Project | [Apache License 2.0](LICENSE) |

The full MIT license text for Shizuku-API is in
[`LICENSES/Shizuku-API-MIT.txt`](LICENSES/Shizuku-API-MIT.txt). The full Apache
License 2.0 text is in [`LICENSE`](LICENSE).

## Research and reference projects

The exploit port and app were developed with reference to public GhostLock
research and device-port projects, including:

- GhostLock-Galaxy
- ghostlock-cve-2026-43499-4.19-k40
- ghostlock-z3q
- mrx-w09-ghostlock
- Root My Galaxy Payloads

Those projects are not bundled in this repository. Their licenses are
Apache License 2.0 and MIT.

Some interfaces, structure offsets, and protocol details in the port were
documented from the behavior and layout of an earlier closed exploit binary
used by the S10 Root app on the target firmware. No binary, firmware image, or
decompiler output from it is included in this repository. See
[`s10ghostlock-port/README.md`](s10ghostlock-port/README.md#provenance).
