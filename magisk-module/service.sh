#!/system/bin/sh
# Magisk late-start: enable Ethernet Config and register blissethernet after boot.
# Mirrors init/ethernet_config.rc for non-ROM Magisk installs.

while [ "$(getprop sys.boot_completed)" != "1" ]; do
    sleep 1
done

pm enable com.example.ethernetconfig 2>/dev/null
am start-service -n com.example.ethernetconfig/.aidl.BlissEthernetService --user 0 2>/dev/null
