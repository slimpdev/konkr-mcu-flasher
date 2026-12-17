# KONKR MCU Flasher · Community Edition

**v0.1.0-alpha · local community candidate · CI builds are diagnostic only**

This unofficial Android app prepares the v8.1 Alpha 6 SPI stability fix for the KONKR Pocket FIT Elite using the exact KR02 B stock v8 application image. The two-byte change runs inside the controller. It applies no Android input filter and could affect controller behavior under both Android and Linux. The existing [Input Fix](https://github.com/slimpdev/konkr-pocket-fit-input-fix) is a separate project with different risks.

**A failed MCU write can disable the controller.** On one Pocket FIT Elite, the owner completed a supervised stock v8 restore and an Alpha 6 installation from separate Android trial builds. Both controller tests passed. The combined candidate has been checked through its confirmation dialogs without a further transfer. See [hardware validation](docs/Hardware-validation.md) for limitations.

## Project structure

| Component | Source |
|---|---|
| Android app v0.1.0-alpha | [Java UI and session manager](src/dev/slimp/konkrmcu), [Android manifest](AndroidManifest.xml) |
| MCU firmware v8.1 Alpha 6 | [Patch definition](patches/kr02-b-v8.1-alpha6.json), [local patcher](src/dev/slimp/konkrmcu/FirmwarePatch.java) |
| Installation and stock recovery | [ARM64 engine](native/engine.c), [detached worker](assets/session.sh) |
| Evidence and validation | [Research](docs/Research.md), [tests](tests), [test results](TEST-RESULTS.txt) |

The Android app and MCU firmware have independent versions. This repository builds without a checkout of Input Fix. Its original five MCU commits were extracted from [the preview branch](https://github.com/slimpdev/konkr-pocket-fit-input-fix/tree/29e8fc20e2d1cc73d33a94a756790b6b5d4b9237/mcu-android). Each imported commit records its source revision.

## Choose the right build

The **Community alpha** candidate includes both **Install community firmware** and **Restore original firmware**. Both require a working controller, the original application image, a verified backup, at least 60% battery and a successful compatibility check. A charger is recommended but optional. Import reuses a successful device check from the current launch or runs it automatically. **Prepare** always runs a fresh check. Read [Installation](docs/Installation.md) before starting. Never use a stock restore as an automatic response to an interrupted transfer.

## Try the diagnostic build

Build from source using the [build guide](docs/Build.md) or select a successful [MCU Android workflow run](https://github.com/slimpdev/konkr-mcu-flasher/actions/workflows/mcu-android.yml) and download the test artifact. Check its SHA-256 against the included SHA256SUMS.

1. Read the [compatibility matrix and installation guide](docs/Installation.md). All app text is in English.
2. Select **Check compatibility**. A blocked status is expected. On the exact reference platform this requests the vendor root identity and tests a helper with empty input. It never requests a firmware write.
3. Use **Test controller** and follow the [calibration guide](docs/Calibration.md). You can do this without root.
4. If you have an authorized original, import it through the system picker. Keep a separate private backup. The app verifies stock v8, creates Alpha 6 locally and checks compatibility automatically if needed. Neither image ships with the app.

See [Recovery](docs/Recovery.md), [FAQ](docs/FAQ.md), [Technical research](docs/Research.md), [Build and test](docs/Build.md), [Security](SECURITY.md), [Changelog](CHANGELOG.md) and [release gates](docs/Hardware-validation.md).

## What the test build can verify

The home screen shows separate results for device checks, vendor root, the private helper, UART ownership, firmware and power. **Not checked** means evidence is missing. **Action required** identifies a step you can take. The expected running GameWindow owner is a valid preflight baseline; exclusive access must be verified separately during an operation. Unknown ownership remains blocking. CI packages block physical writes.

The controller test shows raw stick position, trigger travel and RT peak. Start with both triggers released. Follow the prompts through a right-stick sweep, full travel, button presses and release. A quiet RT alone cannot enable confirmation.

**Screen-off dry run** observes Android sleep and wake events in a separate process. It cannot access the MCU transport. Dozing and full sleep have different results. Neither unlocks an update.

## Transport investigation

[Vendor behavior, root staging, safety review and proposed receive-only rehearsal](docs/Transport-review.md). Compatibility checks use random files to test both staging paths. The receive-only instrument has no enabled hardware launch route.

## Controller guides

Open **Controller calibration** or **Recovery guide** and tap the illustration to enlarge it. The left Navigation button is above the left stick. The lower drawing looks down at the top edge. The community candidate also shows the guide before either preparation. Tap to enlarge it. Viewing the guide never starts an update. Only follow the firmware-mode sequence when an active preparation gives its double beep.

[Calibration reset](assets/calibration.png) · [Firmware-mode reference](assets/firmware-mode.png) · [Application image layout](docs/Flash-layout.md)

## Validation status

One supervised service-only check observed six display-off samples in Dozing with no listed UART owner. The controller worked after restoration. The test did not open the port or enter firmware mode. The former exclusive wake test remains retired after two GameWindow crashes. See [hardware validation](docs/Hardware-validation.md) and [ownership history](docs/Ownership.md).

A supervised receive-only test detected the bootloader on one Elite. The owner reported normal input after a screen cycle. The stock and Alpha 6 trial logs each contained 1,010 ordered acknowledgements, quit, normal startup and a clean exit. Neither was a Flash readback. See [trial evidence and release gates](docs/Hardware-validation.md).

## Support Development

**Enjoying KONKR MCU Flasher?**

This project is free and open source, developed independently for the KONKR community. If it helped fix your controller, consider supporting its development.

Support is entirely voluntary. Every feature and firmware operation is free. There are no ads, trackers, payment SDKs or donation prompts. Select [**Support developer**](https://ko-fi.com/slimpdev) in the Device panel or About to open Ko-fi in your browser.

The [MIT license](LICENSE) covers project code. The bundled [Roboto Mono](https://github.com/googlefonts/RobotoMono/tree/7bf0b33178844cc7d0c9915b746ece1be7f46bea) uses the [SIL Open Font License](assets/OFL.txt). No vendor firmware distribution rights are implied.
