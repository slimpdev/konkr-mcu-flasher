# Installation guide and compatibility matrix

| Check | Requirement | Current status |
|---|---|---|
| Product | Pocket FIT Elite, device PocketFITElite | Exact match required |
| Platform | SM8750P, sun, arm64-v8a | Checked before the vendor probe |
| Android build | 01.00_20260409_private_user | Other builds blocked |
| Controller | Working 4001:0428 joystick on the reference platform | Optional input test before flashing, required afterward |
| Root | Vendor xsu, uid 0, u:r:xsud:s0 | Verified from the APK on one Elite |
| UART | Expected GameWindow owner before pause, free before open, exclusive during transfer | A baseline pass does not establish exclusive access |
| Power | At least 60% battery. USB or AC power is recommended and optional | Both targets require a verified CPU wake lock and an awake display policy before authorization |
| Recovery | Separate verified original stock v8 backup | Stock restore tested on one working unit. Interrupted-write recovery is not guaranteed |
| Prior session | Resolved ticket, no concurrent updater | Required |
| Mobile bootloader sequence | Confirmed display off and free UART, then boot marker | Tested on one Elite |

KR02 AB, non-Elite Pocket FIT, other AYANEO devices and unknown variants are excluded. A cached version, input ID, image hash or platform alone cannot establish MCU identity. The app never reports the installed firmware based on these values.

## Local installation

1. Download the signed APK and SHA256SUMS from the [v0.1.1-alpha release](https://github.com/slimpdev/konkr-mcu-flasher/releases/tag/v0.1.1-alpha). Compare the APK SHA-256 before installation. GitHub Actions artifacts are diagnostic builds. They cannot perform updates. If switching from a test build, export the original and your diagnostics first. Android may require uninstalling a differently signed build, which erases its local data. Never uninstall or clear data with an unresolved session.
2. Open the APK from Files. If Android asks, allow installation for this file source and revoke that allowance afterwards. The app uses a separate package, dev.slimp.konkrmcu. No PC or ADB is required to use it.
3. **Test controller** is optional before flashing. You can run **Check compatibility** before importing or let the app run it after import. Review any reported failures. If xsu is unavailable, stop there. Do not modify the OS or install a root framework.

### Verify the release

Install over the signed v0.1.0-alpha without uninstalling or clearing storage to keep local images and session records. Never update during a running operation. Compare the APK SHA-256 with the release SHA256SUMS. With Android SDK Build Tools you can also run `apksigner verify --verbose --print-certs KONKR-MCU-Flasher-0.1.1-alpha.apk`. The release signing certificate SHA-256 is `e341d72a2799d435ebe6582ba7322ebe4458a1fa5b48e4264898b27ee69fe36f`. The certificate identifies the signer across updates. The APK digest changes with each build.

## Obtaining the original

Request the original **Pocket FIT Elite KR02 B controller firmware version 8** from AYANEO support or use your own authorized backup of its update package. Ask for the exact B payload and recovery instructions. A current updater may offer a different version. The factory Android image and the cached version number are not reliable sources. No verified public v8 download or dependable on-device cache was found.

Use **Import original firmware** to select the original file (usually dfu_update_b_kr02.bin) or a small unencrypted ZIP containing the exact unmodified file. For a larger package extract the vendor payload locally first. ZIP inspection stops at 512 entries or 32 MiB of input or expanded data. No archive paths are written to disk. Renaming a different file cannot make it valid.

The accepted image has 58,568 bytes and SHA-256 `fd48a4b0852e3f888874cf1acce4ca2cfd7225ad3b40581e144d69a6a9f1e3cd`. The app stores it privately and verifies the derived image before allowing export. Use **Back up original stock v8** to preserve your copy outside app storage. Never post either image publicly.

## Community alpha only

1. Import the exact stock v8 file. The app verifies a protected backup outside app storage and creates it if missing. A completed stock trial can supply this copy. Keep a separate PC backup as well. **Back up original stock v8** exports a copy to a private location of your choice and checks it after saving.
2. Charge to at least 60% and make media audio audible. A charger is recommended. **External power · Optional** does not block preparation. Import reuses a successful device check from this launch or runs it automatically. Power, the controller and firmware are checked again. Resolve any outstanding items before continuing. Use only a working controller with a known recovery path.
3. Choose **Install community firmware** for Alpha 6 or **Restore original firmware** for stock v8. Review the guide in the warning. Tap it to enlarge. **Decline** returns without preparing anything.
4. **Prepare** repeats the full compatibility check before starting a single attempt. Wait for the screen-off prompt. Turn off the display and wait for the double beep. If it does not sound, stop. Do not try the shortcut.
5. After the beep, hold Navigation above the left stick for two seconds. **Physically press Power once. Do not wake the screen using the fingerprint sensor.** Keep holding Navigation for three more seconds and release it. Use a finger that is not enrolled for fingerprint unlock. After releasing Navigation, swipe or enter your PIN if prompted. With Screen lock set to None, wait for the bootloader result without swiping. Three receive-only tests confirmed entry in this mode on the reference Elite, about six seconds after Power. Timing alone does not confirm entry. Do not repeat the sequence or press Power again. Only the MCU marker confirms bootloader entry.
6. Only after bootloader detection, review **Authorize physical write** and confirm the named target within 45 seconds. Keep the screen on. If a charger is connected, leave it in place. Do not press Power during transfer.
7. Only after **Transfer confirmed**, restart Android once and reopen Flasher. If prompted, open AYASettings and return without starting an update. Complete [the controller test](Calibration.md). For any other result, follow [Recovery](Recovery.md).
