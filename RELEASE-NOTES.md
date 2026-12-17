# KONKR MCU Flasher v0.1.0-alpha

Did your Pocket FIT Elite start registering random button presses after you updated to MCU firmware v9? Or are you on v8 and seeing the right trigger (RT) activate when you move the right stick without touching the trigger? **v8.1 Alpha 6 can help with both.** It replaces v9 with firmware based on stock v8 and adds a two-byte patch that targets the false RT input on v8.

This first public Android release lets you test controller input, install Alpha 6 or restore unmodified stock v8 on a working controller. **Even if your controller runs v9, import the original KR02 B stock v8 file.** The app builds Alpha 6 locally from that file.

> [!WARNING]
> A failed MCU write can disable the controller. Check the [supported configuration and installation steps](https://github.com/slimpdev/konkr-mcu-flasher/blob/v0.1.0-alpha/docs/Installation.md) and [recovery guidance](https://github.com/slimpdev/konkr-mcu-flasher/blob/v0.1.0-alpha/docs/Recovery.md) before starting. If the controller works normally, there is no need to flash.

## Getting started

1. Download **KONKR-MCU-Flasher-0.1.0-alpha.apk** and **SHA256SUMS** from Assets. Verify the APK before installation. GitHub Actions builds are diagnostic only.
2. Check your Elite against the supported Android 16 build `01.00_20260409_private_user`. The app needs the existing vendor root utility, a working controller and at least 60% battery. A charger is recommended.
3. Run **Test controller**. Move the right stick with LT and RT released, then test full trigger travel and all controls. Import your own exact stock v8 image and keep a separate backup. No AYANEO firmware is included.
4. Follow the illustrated prompts. A second manual confirmation is required after bootloader detection. Never retry an interrupted write automatically. After a confirmed transfer, follow the restart prompt and [test the controller again](https://github.com/slimpdev/konkr-mcu-flasher/blob/v0.1.0-alpha/docs/Calibration.md).

## What changed in the controller

We matched eight unexpected RT events on Alpha 5 to values already present in SPI replies. Raising interrupt priority had not resolved the symptom. Alpha 6 changes two bytes to limit the wait for the SPI busy flag. The next 120-second capture recorded zero unexpected RT events in 21,173 complete polls. Timing differed between runs and the physical cause remains unconfirmed.

The Android port follows the PC 0.13.0 procedure. We rehearsed bootloader detection without sending data, then restored stock v8 and installed Alpha 6 in separate supervised Android trials. Both recorded 1,010 ordered acknowledgements, startup and a clean exit. The owner reported normal gameplay on Android and Armada OS.

**Limits** — one Elite, no Flash readback, no battery-only transfer and no separate physical write with the combined release APK. Recovery from an interrupted update cannot be guaranteed.

[Investigation and annotated logs](https://github.com/slimpdev/konkr-mcu-flasher/blob/v0.1.0-alpha/docs/Research.md) · [Hardware results](https://github.com/slimpdev/konkr-mcu-flasher/blob/v0.1.0-alpha/docs/Hardware-validation.md) · [Source and screenshots](https://github.com/slimpdev/konkr-mcu-flasher/tree/v0.1.0-alpha)

![KONKR MCU Flasher on Pocket FIT Elite](https://raw.githubusercontent.com/slimpdev/konkr-mcu-flasher/v0.1.0-alpha/docs/screenshots/home.png)

## Verify the download

APK SHA-256

```text
9f3058d8d83d34590d2c3f3e3fb0df74f3cfd6d8225169067a1bbae0d415f354
```

Release certificate SHA-256

```text
e341d72a2799d435ebe6582ba7322ebe4458a1fa5b48e4264898b27ee69fe36f
```

The public APK uses a dedicated signing key. If you have a test build, export your backups first. Never remove an app with an unresolved session.

Thank you to **AYANEO Support** for their help throughout the investigation. This is an independent, free, open-source community release. [Support development on Ko-fi](https://ko-fi.com/slimpdev) if you find it useful.
