"""Offline ownership evidence only. The physical wake trial has been retired."""
def report(result,digest):
    lines=result.splitlines()
    if any(line in lines for line in ("GAMEWINDOW_UNCONFIRMED","COMPETING_OR_LOST_OWNER",
                                     "GAMEWINDOW_RESTARTED","INCONCLUSIVE","DRIVER_TX CHANGED")):
        raise ValueError("Unsafe ownership or recovery result")
    if not all(lines.count(k)==1 for k in ("BASELINE_GAMEWINDOW","OFF_NO_OWNER","HOLD_STARTED",
        "READY EXCLUSIVE HOLD_ONLY","EXCLUSIVE RELEASED","HOLD COMPLETE","UART_TX_BYTES 0",
        "HOLD_RELEASED","GAMEWINDOW_RETURNED")): raise ValueError("Missing or repeated evidence")
    tx=[k for k in lines if k.startswith("DRIVER_TX ")]
    samples=[k for k in lines if k.startswith("OWNER_SAMPLES ")]
    if len(samples)!=1 or int(samples[0].split()[1])<2: raise ValueError("No independent owner samples")
    if tx not in (["DRIVER_TX UNKNOWN"],["DRIVER_TX UNCHANGED"]): raise ValueError("Uncertain TX")
    return ("KONKR RX 1\nMODE HOLD\nSHA256 "+digest+"\nOWNER SOLE_SAMPLED\nRELEASE CONFIRMED\n"
            "GAMEWINDOW RETURNED\n"+tx[0]+"\nMARKER NOT_TESTED\n")


if __name__=="__main__":
    raise SystemExit("Hardware trial disabled: GameWindow crashed on exclusive wake. Do not retry.")
