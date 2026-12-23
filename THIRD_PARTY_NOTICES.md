# Third-party notices

## Bundled libraries

The app bundles these unmodified prebuilt JAR files in `s10root/libs/`:

| File | Project | Copyright | License |
| --- | --- | --- | --- |
| `api-13.1.5.jar`, `provider-13.1.5.jar`, `aidl-13.1.5.jar`, `shared-13.1.5.jar` | [Shizuku-API](https://github.com/RikkaApps/Shizuku-API) by RikkaApps | Copyright (c) 2021 RikkaW | [MIT License](LICENSES/Shizuku-API-MIT.txt) |

## Build and UI dependencies

The Gradle build resolves these dependencies from Google Maven and Maven
Central and packages them into the APK. They are not copied into this
repository.

| Component | Project | Copyright | License |
| --- | --- | --- | --- |
| Miuix 0.9.4 (`miuix-ui-android`, `miuix-icons-android`) | [compose-miuix-ui/miuix](https://github.com/compose-miuix-ui/miuix) | Copyright compose-miuix-ui contributors | [Apache License 2.0](LICENSE) |
| Jetpack Compose and AndroidX libraries | [AndroidX](https://developer.android.com/jetpack/androidx) by the Android Open Source Project | Copyright The Android Open Source Project | [Apache License 2.0](LICENSE) |
| Kotlin standard library and compiler plugin | [Kotlin](https://kotlinlang.org/) by JetBrains | Copyright JetBrains s.r.o. | [Apache License 2.0](LICENSE) |
| Gradle wrapper (`s10root/gradlew`, `s10root/gradle/wrapper/`) | [Gradle](https://gradle.org/) | Copyright Gradle, Inc. and contributors | [Apache License 2.0](LICENSE) |

The full MIT license text for Shizuku-API is in
[`LICENSES/Shizuku-API-MIT.txt`](LICENSES/Shizuku-API-MIT.txt). The full Apache
License 2.0 text is in [`LICENSE`](LICENSE).

## Research and reference projects

The exploit port and app were developed with reference to public GhostLock
research and device-port projects, including:

- [GhostLock-Galaxy](https://github.com/wxxsfxyzm/GhostLock-Galaxy)
- [ghostlock-cve-2026-43499-4.19-k40](https://github.com/yijiacloud/ghostlock-cve-2026-43499-4.19-k40)
- [ghostlock-z3q](https://github.com/theDavidweng/ghostlock-z3q)
- [mrx-w09-ghostlock](https://gitlab.com/0ch4/mrx-w09-ghostlock)
- [Root My Galaxy Payloads](https://github.com/BuSung-dev/Root-My-Galaxy-Payloads)
- Aster / APatch Miuix UI (GPL-3.0; reviewed for the general Miuix shell layout and screen structure; no source or assets are bundled, and the S10 Root Compose UI is independently written with the Miuix library)

Those projects are not bundled in this repository. Aster is licensed under
GPL-3.0; the other listed projects use Apache License 2.0 or MIT.

Some interfaces, structure offsets, and protocol details in the port were
documented from the behavior and layout of an earlier closed exploit binary
used by the S10 Root app on the target firmware. No binary, firmware image, or
decompiler output from it is included in this repository. See
[`s10ghostlock-port/README.md`](s10ghostlock-port/README.md#provenance).
