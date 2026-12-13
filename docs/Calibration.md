# Controller calibration

Use **Test controller** during normal operation. Watch the two sticks, LT, RT, D-pad, A/B/X/Y, LB/RB and stick clicks. The analog display uses the ranges advertised by Android, including Z/RZ and BRAKE/GAS where available. A dash means no sample or no supported axis. Green indicates a pressed button. The app adds no smoothing, deadzone or input filter.

1. Release both triggers. Reset the test readings, rotate the right stick vigorously and watch the RT peak. Record any unexpected change. A quiet reading alone does not prove that RT works.
2. Complete the right-stick sweep before touching either trigger. If you see a spike, export the report before resetting the readings. Test slow and fast full presses of LT and RT, release, and check travel in both directions on each stick. Press and release all four D-pad directions, A/B/X/Y, LB, RB and both stick clicks. Return the sticks to center. Confirmation requires a connected pad, complete readings and a session that permits it. Export the readings if needed.
3. **Only after a confirmed controller restart and with no update in progress**, if a trigger or stick fails or its range is wrong, hold **LB + RB + D-pad Left + B** together. This is the manual AYANEO calibration reset. Skip it when everything works.
4. Retest full travel and release. Confirm only if all controls actually respond. Recheck after sleep and on the next boot. Calibration was needed on the reference handheld, including after switching systems.

For a managed transfer the saved session keeps the check pending across restarts. Closing the prompt does not confirm the controller. A saved log cannot unlock this prompt or confirm a transfer on this device.

[Open the original controller guide](../assets/calibration.png). A brief vibration is the expected reset cue. Verify the result by retesting the full range.
