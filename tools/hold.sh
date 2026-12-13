#!/system/bin/sh
# The previous wake-under-exclusivity trial caused GameWindow crashes.
# Fail before accessing the device, even when called by an older host tool.
echo "Hardware trial disabled: GameWindow crashed on exclusive wake. Do not retry." >&2
exit 20
