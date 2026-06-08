#!/system/bin/sh
pm enable com.example.ethernetconfig 2>/dev/null
am start-service -n com.example.ethernetconfig/.aidl.BlissEthernetService --user 0 2>/dev/null
