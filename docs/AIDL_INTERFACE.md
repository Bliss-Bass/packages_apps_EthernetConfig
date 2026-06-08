# Bliss Ethernet Manager AIDL Interface

This document describes the **Bliss-compatible** AIDL API exposed by the **Ethernet Config** app (`com.example.ethernetconfig`). The interface matches the legacy [Bliss Ethernet Manager](https://docs.blisscolabs.dev/applications/blissethernetmanager/#bliss-ethernet-manager-aidl-interface) so existing integrations can migrate with minimal changes.

The service registers a system binder named **`blissethernet`**, which powers both the Java/Kotlin client API and `adb shell service call blissethernet`.

---

## Prerequisites

- **Ethernet Config** installed and running (typically as a privileged/system app).
- The `blissethernet` service registered in `ServiceManager` (started automatically at boot via `BlissEthernetBootReceiver`).
- For third-party apps: caller must be **authorized** (see [Authorization](#authorization)).

---

## IP assignment modes

Use these integer values with `getIpAssignment` / `setIpAssignment` (see `BlissEthernetAssignment`):

| Value | Constant     | Meaning                                      |
|------:|--------------|----------------------------------------------|
| 0     | `UNASSIGNED` | Interface administratively down / unassigned |
| 1     | `DHCP`       | Automatic IP via DHCP                        |
| 2     | `STATIC`     | Static IP, gateway, and DNS                  |

**Static IP address format:** `<IPv4>/<prefix>` (e.g. `192.168.1.100/24`). This combines IP and subnet mask in one field, consistent with the Bliss Ethernet Manager UI.

---

## Bliss Ethernet Manager AIDL Interface

### Gradle (client app)

Copy AIDL stubs into your project, or consume a prebuilt JAR:

```gradle
// Option A: AIDL sources in your module (recommended)
android {
    buildFeatures {
        aidl = true
    }
}

// Option B: Prebuilt stubs JAR (same pattern as Bliss Bass)
implementation fileTree(dir: 'system_libs/', include: ['*.jar'])
```

See [`system_libs/README.md`](../system_libs/README.md) for packaging notes.

### Java

```java
import org.blissos.ethernet.BlissEthernetManager;
import org.blissos.ethernet.BlissEthernetAssignment;

BlissEthernetManager blissEthernetManager = BlissEthernetManager.getInstance(context);

String[] interfaces = blissEthernetManager.getAvailableInterfaces();
boolean up = blissEthernetManager.isAvailable("eth0");

blissEthernetManager.setIpAssignment("eth0", BlissEthernetAssignment.STATIC);
blissEthernetManager.setIpAddress("eth0", "192.168.1.100/24");
blissEthernetManager.setGateway("eth0", "192.168.1.1");
blissEthernetManager.setDnses("eth0", new String[] { "8.8.8.8", "8.8.4.4" });
```

### Kotlin

```kotlin
import org.blissos.ethernet.BlissEthernetManager
import org.blissos.ethernet.BlissEthernetAssignment

val blissEthernetManager = BlissEthernetManager.getInstance(context)

val interfaces = blissEthernetManager.getAvailableInterfaces()
val available = blissEthernetManager.isAvailable("eth0")

blissEthernetManager.setIpAssignment("eth0", BlissEthernetAssignment.STATIC)
blissEthernetManager.setIpAddress("eth0", "192.168.1.100/24")
blissEthernetManager.setGateway("eth0", "192.168.1.1")
blissEthernetManager.setDnses("eth0", arrayOf("8.8.8.8", "8.8.4.4"))
```

### Manifest (client app)

```xml
<uses-permission android:name="org.blissos.ethernet.permission.ACCESS_ETHERNET_MANAGER" />
```

The permission is defined by the Ethernet Config server app with `protectionLevel="signature|privileged"`. Grant it via platform signing, priv-app whitelist, or the server allowlist (below).

### AIDLs

Source files in this repository:

- `app/src/main/aidl/org/blissos/ethernet/IBlissEthernet.aidl`
- `app/src/main/aidl/org/blissos/ethernet/IBlissEthernetServiceListener.aidl`

**`IBlissEthernet.aidl`:**

```aidl
package org.blissos.ethernet;

import org.blissos.ethernet.IBlissEthernetServiceListener;

interface IBlissEthernet {
    String[] getAvailableInterfaces();
    boolean isAvailable(String iface);
    void setListener(in IBlissEthernetServiceListener listener);

    void setInterfaceUp(String iface);
    void setInterfaceDown(String iface);

    String getEthernetMacAddress(String ifname);
    int getIpAssignment(String iface);
    void setIpAssignment(String iface, int assignment);
    String getIpAddress(String iface);
    void setIpAddress(String iface, String ipAddress);
    String getGateway(String iface);
    void setGateway(String iface, String gateway);
    String[] getDnses(String iface);
    void setDnses(String iface, in String[] dnses);
}
```

**`IBlissEthernetServiceListener.aidl`:**

```aidl
package org.blissos.ethernet;

oneway interface IBlissEthernetServiceListener {
    void onAvailabilityChanged(String iface, boolean isAvailable);
}
```

### Method reference

| Method | Description |
|--------|-------------|
| `getAvailableInterfaces()` | Returns names of detected Ethernet interfaces (e.g. `eth0`, `eth1`). |
| `isAvailable(String iface)` | Whether the interface is available to the system Ethernet stack. |
| `setListener(IBlissEthernetServiceListener listener)` | Registers a listener for availability changes (`null` to clear). Immediately receives a snapshot per interface; later updates fire on link changes. |
| `setInterfaceUp(String iface)` | Brings the interface up (`ip link set … up` or `EthernetManager`). |
| `setInterfaceDown(String iface)` | Brings the interface down. |
| `getEthernetMacAddress(String ifname)` | MAC address from sysfs or `NetworkInterface`. |
| `getIpAssignment(String iface)` | Current mode: `0` UNASSIGNED, `1` DHCP, `2` STATIC. |
| `setIpAssignment(String iface, int assignment)` | Sets UNASSIGNED / DHCP / STATIC for the interface. |
| `getIpAddress(String iface)` | Static address as `ip/prefix`, or empty if not static. |
| `setIpAddress(String iface, String ipAddress)` | Sets static IP (and prefix); applies configuration. |
| `getGateway(String iface)` | Default gateway, or empty. |
| `setGateway(String iface, String gateway)` | Sets gateway on the interface configuration. |
| `getDnses(String iface)` | DNS servers (primary, optional secondary). |
| `setDnses(String iface, String[] dnses)` | Sets one or two DNS servers. |

Partial updates (`setIpAddress`, `setGateway`, `setDnses`) merge with the current interface configuration before applying.

---

## Authorization

Access to `IBlissEthernet` is restricted. A call succeeds only if the caller is one of:

1. **System UID** or **shell UID** (e.g. `adb shell service call …`)
2. **Same app** as the server (`com.example.ethernetconfig`)
3. Holder of **`org.blissos.ethernet.permission.ACCESS_ETHERNET_MANAGER`**
4. Package listed in **`bliss_ethernet_authorized_packages`**, or **allow-all mode** enabled (see below):

   `app/src/main/res/values/authorized_packages.xml`

Example allowlist entry:

```xml
<string-array name="bliss_ethernet_authorized_packages" translatable="false">
    <item>com.example.myclient</item>
</string-array>
```

### Allow all packages (open AIDL access)

Use **one** of these in `authorized_packages.xml` (then rebuild/reinstall the server app):

**Option A — boolean (recommended for product flavors)**

```xml
<bool name="bliss_ethernet_allow_all_packages">true</bool>
```

**Option B — sentinel in the string array**

```xml
<string-array name="bliss_ethernet_authorized_packages" translatable="false">
    <item>*</item>
</string-array>
```

When either is active, any installed app’s package may pass the allowlist check. System/shell/permission rules are unchanged. **Do not use in production** unless you accept that any app can reconfigure Ethernet via AIDL.

Unauthorized callers receive `SecurityException`.

---

## Bliss Ethernet Manager ADB Interface

The binder is exposed as a raw system service for debugging and scripting:

```bash
adb shell service call blissethernet <code> [parameters...]
```

**`<code>`** is the 1-based transaction ID matching the AIDL method order below.

### Method codes

| Code | AIDL method | Parameters (`service call` types) |
|-----:|-------------|-----------------------------------|
| 1 | `getAvailableInterfaces` | — |
| 2 | `isAvailable` | `s16` interface name |
| 3 | `setListener` | listener binder (uncommon from shell) |
| 4 | `setInterfaceUp` | `s16` interface name |
| 5 | `setInterfaceDown` | `s16` interface name |
| 6 | `getEthernetMacAddress` | `s16` interface name |
| 7 | `getIpAssignment` | `s16` interface name |
| 8 | `setIpAssignment` | `s16` iface, `i32` assignment |
| 9 | `getIpAddress` | `s16` interface name |
| 10 | `setIpAddress` | `s16` iface, `s16` `ip/prefix` |
| 11 | `getGateway` | `s16` interface name |
| 12 | `setGateway` | `s16` iface, `s16` gateway |
| 13 | `getDnses` | `s16` interface name |
| 14 | `setDnses` | `s16` iface, string array |

### Examples

**1. getAvailableInterfaces**

```bash
adb shell service call blissethernet 1
```

Example result (two interfaces, `eth0` and `eth1`):

```text
Result: Parcel(
  0x00000000: 00000000 00000002 00000004 00740065 '............e.t.'
  0x00000010: 00300068 00000000 00000004 00740065 'h.0.........e.t.'
  0x00000020: 00310068 00000000                         'h.1.....'
)
```

**2. isAvailable**

```bash
adb shell service call blissethernet 2 s16 eth0
```

Example result (`1` = true):

```text
Result: Parcel(00000000 00000001 '........')
```

**7. getIpAssignment**

```bash
adb shell service call blissethernet 7 s16 eth0
```

Returns `i32` assignment: `0` UNASSIGNED, `1` DHCP, `2` STATIC.

**8. setIpAssignment (DHCP)**

```bash
adb shell service call blissethernet 8 s16 eth0 i32 1
```

**10. setIpAddress**

```bash
adb shell service call blissethernet 10 s16 eth1 s16 10.1.1.112/24
```

Example result (empty parcel = success):

```text
Result: Parcel(00000000 '....')
```

**12. setGateway**

```bash
adb shell service call blissethernet 12 s16 eth0 s16 192.168.1.1
```

### Verify service registration

```bash
adb shell service list | grep blissethernet
```

If the service is missing after install, reboot so `BlissEthernetBootReceiver` runs, or start it manually:

```bash
adb shell am startservice -n com.example.ethernetconfig/.aidl.BlissEthernetService
```

`BlissEthernetService` is not exported and has no manifest `android:permission`; only **AIDL method calls** are gated by `ACCESS_ETHERNET_MANAGER` / the package allowlist. Shell UID can use `service call blissethernet` without that permission.

---

## Server implementation (this project)

| Component | Role |
|-----------|------|
| `BlissEthernetService` | Hosts binder; registers `blissethernet` in `ServiceManager` |
| `BlissEthernetBinder` | `IBlissEthernet.Stub` + authorization |
| `BlissEthernetController` | Maps AIDL to `EthernetManagerWrapper` |
| `BlissEthernetManager` | Client singleton (`getService("blissethernet")`) |
| `BlissEthernetBootReceiver` | Starts `BlissEthernetService` on `BOOT_COMPLETED` (when package is not stopped) |
| `init/ethernet_config.rc` | ROM init hook: `start-bliss-ethernet` on `sys.boot_completed=1` |
| `BlissEthernetAvailabilityMonitor` | Fires `onAvailabilityChanged` while service is running |

Underlying configuration uses `EthernetManager` (reflection), root `app_process`, or `ip` commands depending on device capabilities—see [SETUP_GUIDE.md](../SETUP_GUIDE.md).

---

## Compatibility notes

- **Package namespace:** `org.blissos.ethernet` (unchanged from Bliss Ethernet Manager).
- **Service name:** `blissethernet` (unchanged).
- **AIDL signatures:** Match the published Bliss Co-Labs interface.
- **Listener:** `setListener` delivers `onAvailabilityChanged` via `BlissEthernetAvailabilityMonitor` while `BlissEthernetService` is running (link up/down per interface).
- **Boot start:** ROM builds use `init/ethernet_config.rc`; Magisk installs use `magisk-module/service.sh`. Service starts at boot, not when Ethernet link is detected.

For deployment and Magisk/system install steps, see [SETUP_GUIDE.md](../SETUP_GUIDE.md).
