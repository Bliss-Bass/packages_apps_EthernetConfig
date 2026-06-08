#!/system/bin/sh
# Start BlissEthernetService after boot.
# System priv-apps begin in the "stopped" state until first user launch, which
# blocks BOOT_COMPLETED delivery to BlissEthernetBootReceiver. This script is
# invoked from init once sys.boot_completed=1 (runs as system).

pm enable com.example.ethernetconfig 2>/dev/null
am start-service -n com.example.ethernetconfig/.aidl.BlissEthernetService --user 0 2>/dev/null
