# KONKR MCU Flasher

**Pocket FIT Elite · Android app v0.1.1-alpha · Controller firmware v8.1 Alpha 6**

Did your Pocket FIT Elite start registering random button presses after you updated to MCU firmware v9? Or are you on v8 and seeing the right trigger (RT) activate when you move the right stick without touching the trigger? **v8.1 Alpha 6 can help with both.** It replaces v9 with firmware based on stock v8 and adds a two-byte patch that targets the false RT input on v8.

KONKR MCU Flasher lets you test controller input and install Alpha 6 from Android. Whether your controller runs v8 or v9, import your own original KR02 B stock v8 file. The app builds Alpha 6 locally and can also restore unmodified stock v8 on a working controller. The firmware runs inside the controller, so it can affect input in both Android and Armada OS.

[**Download the signed APK**](https://github.com/slimpdev/konkr-mcu-flasher/releases/download/v0.1.1-alpha/KONKR-MCU-Flasher-0.1.1-alpha.apk) · [Checksums and release notes](https://github.com/slimpdev/konkr-mcu-flasher/releases/tag/v0.1.1-alpha) · [Installation](docs/Installation.md) · [Recovery](docs/Recovery.md)

> [!WARNING]
> **Experimental firmware for one tested Pocket FIT Elite configuration.** A failed write can disable the controller. If your controls work normally, there is no need to flash. Read the recovery guide first. Never retry an interrupted write automatically.

| Compatibility and local patch verification | Controller test during a stick and trigger check |
|:---:|:---:|
| [![Home screen showing verified stock v8 and Ready status](docs/screenshots/home.png)](docs/screenshots/home.png) | [![Controller test showing both sticks, LT and RT readings, buttons and trigger peaks](docs/screenshots/controller.png)](docs/screenshots/controller.png) |

## Before you start

- **Hardware** — Pocket FIT Elite, SM8750P, Android 16 build `01.00_20260409_private_user`, a working built-in controller and the supported vendor `xsu` environment. Other variants and Android builds are blocked.
- **Original file** — supply your own authorized KR02 **B** stock v8 application image, 58,568 bytes. The app verifies the full SHA-256, creates Alpha 6 locally and checks the result. Neither image is distributed. An AB package or a dump of an already patched controller cannot substitute for stock v8.
- **Power** — at least 60% battery. A charger is recommended. The mobile transfer trials used external power. Battery-only flashing remains unverified.
- **Backups** — keep the original file on a separate device. Import verifies a protected stock copy or creates one. The app cannot read back the MCU or determine its installed version from the file.

**Test controller** is optional before flashing. Circle the right stick with both triggers released and watch the RT peak. Then test real LT and RT travel, both sticks and the buttons. Follow the [full input check](docs/Calibration.md).

Import the original file. The app reuses a successful device check from this launch or runs it automatically. **Ready** enables preparation. Each operation requires a fresh check and two manual confirmations. Follow the [step-by-step guide](docs/Installation.md) and wait for the app's cues. Do not try the firmware-mode shortcut on its own.

After a confirmed transfer, follow the restart prompt, reopen Flasher and complete the required controller test. Reset calibration only if needed. If the result is uncertain, preserve the session and follow [Recovery](docs/Recovery.md).

## How we got here

We recorded controller traffic alongside Android input while moving the right stick without touching the triggers. On Alpha 5, eight unexpected RT events matched values already present in the incoming SPI data. Raising interrupt priority had not solved it. Alpha 6 instead limits how long the controller polls the SPI busy flag. One 120-second capture then showed **zero unexpected RT events in 21,173 complete polls**. Timing differed between runs, so the exact physical cause remains open.

The Android port grew out of the PC 0.13.0 flasher. We verified the application image layout, handled GameWindow's ownership of the serial port, rehearsed bootloader detection without sending data and tested stock restoration before installing Alpha 6. Both supervised Android trials recorded 1,010 ordered acknowledgements and controller startup. The owner subsequently reported normal gameplay on Android and Armada OS on that Elite.

[Read the investigation with annotated logs](docs/Research.md) · [Hardware validation](docs/Hardware-validation.md) · [Flash layout](docs/Flash-layout.md) · [UART ownership](docs/Ownership.md)

## Source and verification

The [Android app](src/dev/slimp/konkrmcu), [patch definition](patches/kr02-b-v8.1-alpha6.json), [ARM64 transfer engine](native/engine.c) and [session worker](assets/session.sh) live in this repository. The original five MCU commits retain their authorship from the [preview branch](https://github.com/slimpdev/konkr-pocket-fit-input-fix/tree/29e8fc20e2d1cc73d33a94a756790b6b5d4b9237/mcu-android). The [Android Input Fix](https://github.com/slimpdev/konkr-pocket-fit-input-fix) is a separate project.

GitHub Actions produces **diagnostic builds with writing disabled**. Use the signed release above for the community build. Test builds use different signing keys. Never uninstall or clear data with an unresolved session.

[Build and tests](docs/Build.md) · [FAQ](docs/FAQ.md) · [Security](SECURITY.md) · [Changelog](CHANGELOG.md) · [License](LICENSE)

## Acknowledgements

Thank you to **AYANEO Support** for their help throughout the investigation. This unofficial community project is maintained independently by slimpdev.

## Support Development

**Enjoying KONKR MCU Flasher?**

This project is free and open source, developed independently for the KONKR community. If it helped fix your controller, consider supporting its development.

Support is entirely voluntary. Every feature and firmware operation is free. There are no ads, trackers, payment SDKs or donation prompts. Select [**Support developer**](https://ko-fi.com/slimpdev) in the Device panel or About to open Ko-fi in your browser.

The [MIT license](LICENSE) covers project code. The bundled [Roboto Mono](https://github.com/googlefonts/RobotoMono/tree/7bf0b33178844cc7d0c9915b746ece1be7f46bea) uses the [SIL Open Font License](assets/OFL.txt). No vendor firmware distribution rights are implied.
