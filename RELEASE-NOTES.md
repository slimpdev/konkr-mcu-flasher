# KONKR MCU Flasher v0.1.1-alpha

This update changes the Android app only. Controller firmware **v8.1 Alpha 6** is unchanged. If you already run Alpha 6, you do not need to flash again.

- Both firmware targets report why bootloader detection stopped, how many bytes arrived and how long the check ran. The app only suggests a screen cycle after verified pre-write cleanup.
- Recover the active session after app data loss. Export stock and session logs before using **Reset application data**. Unresolved writes block reset.
- **Close failed session** restores AYANEO services and power settings after a verified failure before writing. Interrupted writes and uncertain results stay locked with their logs.
- The manual controller test is optional before flashing and required after a confirmed transfer. Controller detection and both manual confirmations remain mandatory.
- A disabled **Install community firmware** button now explains what needs attention.
- **IMPORTANT: Physically press the Power button. Do not wake the screen using the fingerprint sensor.**

## Installation

Install the signed APK over the public v0.1.0-alpha to keep local files and session history. Check SHA256SUMS first. Never update during a transfer or clear app data to resolve a session. Test builds may have a different signature.

For the supported Pocket FIT Elite only. Bring your own exact KR02 B stock v8 file. Charge to at least 60%. A charger is recommended. A failed write can disable the controller. Never retry an interrupted write automatically.

[Installation](https://github.com/slimpdev/konkr-mcu-flasher/blob/v0.1.1-alpha/docs/Installation.md) · [Recovery](https://github.com/slimpdev/konkr-mcu-flasher/blob/v0.1.1-alpha/docs/Recovery.md)
