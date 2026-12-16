# Build and test

Use JDK 21, Python 3.12 and Android SDK platform 35 with Build Tools 35.0.0. Set ANDROID_HOME to the SDK root. The freestanding transport uses the original project's Zig-distributed Clang and LLD. No NDK, Gradle, ADB or vendor files are needed to build.

Run from the root of this repository in an isolated Python environment.

```sh
python -m pip install ziglang==0.14.1 unicorn==2.1.4 pyelftools==0.33
python tests/project.py
python build.py
python tests/emulate.py
```

On Linux also run the mock Android services and PTY tests with a host C compiler.

```sh
python tests/guards.py
python tests/receive.py
python tests/pty_host.py
python tests/pty_host.py --stock
(cd build && sha256sum -c SHA256SUMS)
```

On Windows use PowerShell `Get-FileHash build/KONKR-MCU-Flasher-0.1.0-alpha.apk` and compare against build/SHA256SUMS. The build invokes apksigner verify and inspects the final ZIP allowlist, image size and vector signature. It checks each packaged helper against the compiled ELF. No image is needed by CI. The PTY fixture substitutes a synthetic digest in temporary test source only. The ARM64 emulator intercepts syscalls and checks malformed inputs against the actual binaries.

## Private regression run

Keep the original, candidate and raw 0.13.0 transcript outside the checkout. The paths in this example are placeholders.

```sh
python tests/project.py /private/dfu_update_b_kr02.bin
python build.py /private/dfu_update_b_kr02.bin /private/dfu_update_b_kr02_v81_alpha6.bin /private/alpha6-result.log
python tests/emulate.py /private
python tests/pty_host.py /private/dfu_update_b_kr02_v81_alpha6.bin
python tests/pty_host.py --stock /private/dfu_update_b_kr02.bin
```

The private run compares the candidate byte for byte, validates a previous real log and injects faults into both ARM64 engines. It never reads MCU Flash.

## Android UI checks

Run tests/android_smoke.py only on a disposable Android 35 x86_64 emulator. It uses adb -e, verifies the emulator property, changes the virtual device locale to Russian and reboots the emulator. It checks English labels, layout rotation, locked actions, controller disconnection, sleep and a cold launch. Screenshots stay in build/.

## Private validation

The normal build embeds a disabled policy. CI refuses a private trial configuration. The supervised stock build binds to a pre-existing, verified receive log on the reference console and requires the original stock file at build time. Never distribute a private trial package or its receipt. The local combined build requires the exact original and candidate binaries, the PC 0.13.0 transcript, the stock Android transcript and the Alpha 6 Android transcript in that order. Run the following in a private environment with MCU_COMMUNITY set to 1 and both trial variables unset.

```sh
python build.py /private/stock.bin /private/alpha6.bin /private/pc.log /private/android-stock.log /private/android-alpha.log
```

The build checks both helper digests and replays all transcripts offline. No private transcript, ticket, device identifier or firmware image is packaged. The combined build uses the validated platform profile, a separate verified backup, a fresh operation record and per-session authorization for either target. Its local key is for testing only. CI rejects this profile.

## Distribution

The workflow uploads only the test APK and SHA256SUMS plus separate emulator screenshots. Each clean build creates a disposable test key. These APKs are unsuitable for public releases. Firmware v8.1 Alpha 6 is versioned independently. The first planned app tag is `v0.1.0-alpha`. Use a separate persistent release key held outside Git in a protected signing environment, verify its certificate, regenerate SHA256SUMS after signing and require explicit maintainer approval. No publishing job is configured.

## Diagnostics

Only the main APK is built. Source for the earlier standalone receiver UI is retained for historical review. The APK audit checks both original PNG guides byte for byte. Run the synthetic layout tests with `python tests/layout.py` and the service lifecycle mocks with `python tests/services.py`. Never upload private inputs, device journals or signing material.
