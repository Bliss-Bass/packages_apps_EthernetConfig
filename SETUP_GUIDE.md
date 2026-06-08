# Ethernet Config — Setup Guide

Ethernet Config is a **privileged system application** for managing wired Ethernet on Android. It provides a Material UI for DHCP and static IP setup, persists settings across reboots, and exposes a **Bliss-compatible AIDL API** (`org.blissos.ethernet`) so other authorized apps can configure interfaces programmatically.

| | |
|---|---|
| **Package** | `com.example.ethernetconfig` |
| **Shared UID** | `android.uid.system` (platform-signed builds only) |
| **Min SDK** | 24 (Android 7.0) |
| **Target SDK** | 34 |
| **AIDL service** | `blissethernet` (see [docs/AIDL_INTERFACE.md](docs/AIDL_INTERFACE.md)) |

---

## What this app does

- **Multiple Ethernet interfaces** — discover `eth0`, `eth1`, USB adapters, etc.; refresh and select per interface.
- **DHCP and static IP** — IP, subnet mask, gateway, primary/secondary DNS with validation and rollback on failure.
- **Live status** — link state, current addresses, and mode via `ConnectivityManager` and root-assisted reads where needed.
- **Bliss-compatible AIDL** — same `IBlissEthernet` contract as [Bliss Ethernet Manager](https://docs.blisscolabs.dev/applications/blissethernetmanager/); `adb shell service call blissethernet` works the same way.
- **Configuration storage** — last applied settings saved in app storage.

On recent Android versions (especially **Android 13+**), applying Ethernet settings through the normal app sandbox is unreliable. This project is designed as a **system / priv-app** with optional **Magisk root** fallback (`app_process` + `EthernetConfigurator`) when platform APIs are still blocked.

---

## Requirements

### Full system app (recommended for production)

- App built with **platform certificate** and installed on **`system_ext`** (or `system`) as a **privileged** app.
- Priv-app permission whitelist installed (see `magisk-module/system/etc/permissions/privapp-permissions-ethernetconfig.xml`).
- Permissions used: `CONNECTIVITY_INTERNAL`, `MANAGE_ETHERNET_NETWORKS`, `WRITE_SECURE_SETTINGS`.

### Magisk / root fallback (development & aftermarket devices)

- **Magisk** (or equivalent root) for `su` and `app_process` elevation.
- USB or built-in Ethernet adapter.
- User grants **root** when the app applies configuration (Magisk superuser prompt).

### Host machine (build & deploy)

| Tool | Purpose |
|------|---------|
| **JDK 17** | Gradle builds |
| **Android SDK** | `compileSdk 34`, platform tools |
| **ADB / Fastboot** | Install, debug, unlock (device-specific) |
| **Gradle** | `./gradlew assembleDebug` |

---

## Build from source

### Debug APK (Gradle)

```bash
git clone https://github.com/crazylin/android-ethernet-config.git
cd android-ethernet-config
chmod +x gradlew
./gradlew assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`

CI builds are published as GitHub Actions artifacts on push to `main` / `master`.

### Unit tests

```bash
./gradlew testDebugUnitTest
```

### AOSP / ROM integration

The tree includes `Android.bp` and `ethernet_config.mk` for building inside a Bliss Bass / AOSP tree:

1. Vendor this project under your tree (e.g. `packages/apps/EthernetConfig/`).
2. Add to your product makefile:

   ```makefile
   $(call inherit-product, packages/apps/EthernetConfig/ethernet_config.mk)
   ```

3. Build `EthernetConfig` — Soong module settings:
   - `platform_apis: true`
   - `certificate: "platform"`
   - `privileged: true`
   - `system_ext_specific: true`
   - AIDL: `aidl: { local_include_dirs: ["app/src/main/aidl"] }` in `Android.bp` (do not use `export_aidl_headers` on `android_app`; Lineage/A12 Soong rejects it)

4. Ensure `privapp-permissions-ethernetconfig.xml` is copied to  
   `system_ext/etc/permissions/` (already defined in `ethernet_config.mk`).

This is the **intended production path**: platform-signed APK, system UID, full `EthernetManager` access, and `ServiceManager` registration for `blissethernet`.

---

## Installation

Choose one path. **ROM integration** unlocks the full system app; **Magisk** is common on rooted retail devices but may still depend on root for applying config on Android 15.

### Option A — Privileged app via Magisk module

1. Build the APK (above).
2. Place it in the module layout:

   ```text
   magisk-module/system/priv-app/EthernetConfig/EthernetConfig.apk
   ```

3. Create the module ZIP from the `magisk-module/` directory (APK + `module.prop` + `META-INF/` + `system/etc/permissions/`).

   ```bash
   cd magisk-module
   zip -r ../ethernet-config-module.zip .
   ```

4. Install on device:

   ```bash
   adb push ethernet-config-module.zip /sdcard/Download/
   adb shell "su -c 'magisk --install-module /sdcard/Download/ethernet-config-module.zip'"
   adb reboot
   ```

The module installs the app under **`/system/priv-app/EthernetConfig/`** and adds the **priv-app permission allowlist**.  

> **Note:** `android:sharedUserId="android.uid.system"` only applies if the APK is signed with the **platform key**. A debug APK in a Magisk module runs as a priv-app but may **not** receive the system UID; configuration then relies on the **root + `app_process`** path in `RootEthernetHelper` / `EthernetConfigurator`.

### Option B — ADB install (quick test only)

```bash
adb install -r app-debug.apk
```

Useful for UI development. Ethernet changes on Android 15+ usually **fail without root or priv-app + platform sign**. Prefer Option A or C for real configuration.

### Option C — Built into the ROM (production)

Flash a build that includes `EthernetConfig` from `ethernet_config.mk`. No separate install step; the app is a permanent system component.

---

## Device preparation (rooted aftermarket example)

Many testers use a rooted tablet with USB Ethernet (e.g. Alldocube iPlay 70 mini Pro, Android 15). Typical steps:

1. Enable **Developer options** → **USB debugging** (and **OEM unlocking** if you need to unlock the bootloader).
2. Install **Magisk** (patch `init_boot` / `boot` per device guides).
3. Verify root:

   ```bash
   adb shell "su -c id"
   # uid=0(root) ...
   ```

4. Install Ethernet Config (Magisk module or ROM build).
5. Plug in USB Ethernet; confirm an interface appears (`eth0`, etc.).

Bootloader unlock and Magisk patching are **device-specific**; follow your OEM or XDA thread rather than duplicating steps here.

---

## Using the app

1. Open **Ethernet Config** from the launcher.
2. Select the target interface (dropdown or type e.g. `eth0`); tap **Refresh** if the list is empty.
3. Choose **DHCP (Auto)** or **Static IP (Manual)**.
4. For static mode, enter IP, subnet mask, gateway, and DNS (primary required).
5. Tap **Apply configuration**.
6. On first apply with root fallback, allow the **Magisk** superuser request.
7. Check the status panel for link state, mode, IP, mask, gateway, and DNS.

Invalid fields show inline errors; gateway outside the subnet shows a confirmation dialog.

---

## Architecture

### High-level flow

```text
┌─────────────────────────────────────────────────────────────┐
│  UI: EthernetConfigActivity  →  EthernetConfigViewModel     │
│       ↓                                                     │
│  EthernetConfigRepository                                   │
│       ↓                                                     │
│  EthernetManagerWrapper  ──┬──► EthernetManager (reflect) │
│                            ├──► RootEthernetHelper          │
│                            │         ↓                      │
│                            │    app_process +               │
│                            │    EthernetConfigurator (root) │
│                            └──► ip / sysfs (read & fallback)│
└─────────────────────────────────────────────────────────────┘
         │
         ▼
┌─────────────────────────────────────────────────────────────┐
│  init/ethernet_config.rc / Magisk service.sh  →  boot start │
│  BlissEthernetBootReceiver  →  BlissEthernetService (boot)  │
│  BlissEthernetService  →  ServiceManager "blissethernet"    │
│  BlissEthernetAvailabilityMonitor  →  onAvailabilityChanged │
│  BlissEthernetBinder   →  BlissEthernetController           │
│  (authorized apps / adb service call)                       │
└─────────────────────────────────────────────────────────────┘
```

### Key components

| File / module | Role |
|---------------|------|
| `EthernetConfigActivity.kt` | Main UI, mode switch, validation display |
| `EthernetConfigViewModel.kt` | MVVM state, apply/validate logic |
| `EthernetConfigRepository.kt` | Apply config, rollback, storage coordination |
| `EthernetManagerWrapper.kt` | EthernetManager reflection, per-interface ops, root reads |
| `RootEthernetHelper.kt` | Launches `app_process` with APK classpath as root |
| `EthernetConfigurator.kt` | Standalone entrypoint; calls `IEthernetManager` as root |
| `NetworkMonitor.kt` | `ConnectivityManager` callbacks for status |
| `ConfigStorage.kt` | `SharedPreferences` persistence |
| `init/ethernet_config.rc` | ROM `sys.boot_completed` hook |
| `init/start-bliss-ethernet.sh` | Enables package and starts AIDL service |
| `magisk-module/service.sh` | Magisk late-start equivalent |
| `BlissEthernetBootReceiver.kt` | Starts AIDL service on `BOOT_COMPLETED` |
| `BlissEthernetAvailabilityMonitor.kt` | Per-interface `onAvailabilityChanged` |
| `BlissEthernetService.kt` | Registers `blissethernet` binder |
| `docs/AIDL_INTERFACE.md` | Full AIDL + ADB reference |

### Why configuration is hard on Android 15

| Approach | Typical result |
|----------|----------------|
| `ip addr add` / `ip route` alone | Overwritten by ConnectivityService / DHCP |
| `EthernetManager` from normal app | Permission / hidden API blocked |
| `pm grant` signature permissions | Not grantable to user/debug builds |
| Legacy `Settings.Global` / `ipconfig.txt` | Ignored on modern builds |
| **Platform priv-app + `EthernetManager`** | Works when properly signed & whitelisted |
| **Root `app_process` + `IEthernetManager`** | Reliable fallback on rooted devices |

---

## Third-party integration (AIDL)

Authorized apps use the **`org.blissos.ethernet`** package:

- Java/Kotlin: `BlissEthernetManager.getInstance(context)`
- Shell: `adb shell service call blissethernet <code> ...`
- Permission: `org.blissos.ethernet.permission.ACCESS_ETHERNET_MANAGER`  
  or package allowlist in `app/src/main/res/values/authorized_packages.xml`  
  (set `bliss_ethernet_allow_all_packages` to `true`, or add `<item>*</item>` to the array, to allow **any** package — see [docs/AIDL_INTERFACE.md](docs/AIDL_INTERFACE.md#allow-all-packages-open-aidl-access))

Complete API, method codes, and examples: **[docs/AIDL_INTERFACE.md](docs/AIDL_INTERFACE.md)**.

Client stub packaging: **[system_libs/README.md](system_libs/README.md)**.

Verify the binder after install:

```bash
adb shell service list | grep blissethernet
```

---

## Troubleshooting

### Configuration fails: `su: not found`

Magisk is not active or root was denied. Open Magisk, confirm installation, and allow superuser for Ethernet Config.

### Configuration fails: `NoSuchMethodException` / reflection errors

Android API drift on your build. Check `EthernetConfigurator.kt` and `EthernetManagerWrapper.kt` against your `EthernetManager` / `IpConfiguration` APIs.

### Apply succeeds but IP does not change

- Confirm root is granted (Magisk → Superuser).
- Check logcat / `app_process` output for `SUCCESS`.
- Ensure the correct interface name is selected.
- On Android 15, confirm you are not relying on plain `ip` commands without `EthernetManager`.

### No interfaces in the dropdown

- Plug in USB Ethernet or enable the onboard port.
- Tap **Refresh**.
- Enter the interface name manually (e.g. `eth0`).
- With root, the app can enumerate via `ip link`; without root, only visible interfaces appear.

### `blissethernet` service missing

New system priv-apps start in Android’s **stopped** state (`stopped=true` in `pm dump`) until the user opens them once. While stopped, **`BOOT_COMPLETED` is not delivered** to `BlissEthernetBootReceiver`, so the binder never registers.

**ROM builds** include `init/ethernet_config.rc`, which runs the `start-bliss-ethernet` binary on `sys.boot_completed=1` to enable the package and start the service. **Magisk** installs use `magisk-module/service.sh` for the same effect.

**Manual start (eng/userdebug with `adb root`):**

```bash
adb root
adb shell am start-service -n com.example.ethernetconfig/.aidl.BlissEthernetService
adb shell service list | grep blissethernet
```

**AIDL smoke test:**

```bash
adb shell service call blissethernet 1          # getAvailableInterfaces
adb shell service call blissethernet 2 s16 eth0 # isAvailable
adb shell service call blissethernet 7 s16 eth0 # getIpAssignment (1=DHCP)
```

- Boot receiver must be `android:exported="true"` (targetSdk 31+ blocks `BOOT_COMPLETED` to non-exported receivers).
- `BlissEthernetService` is intentionally `exported="false"`; AIDL auth is enforced on the binder, not via `am startservice` from shell (uid 2000).
- ROM builds need **system UID** for `ServiceManager.addService`; debug installs may not register the binder.

### `SecurityException` from AIDL client

Caller is not authorized. Grant the signature permission (platform sign), add the package to `bliss_ethernet_authorized_packages`, or call from shell/system.

### Priv-app install but app crashes on boot

Debug APK with `sharedUserId=android.uid.system` will not match the platform cert. Use a **platform-signed** build in the Magisk module, or remove/avoid system UID for debug-only installs (ROM builds only).

---

## Repository & CI

- **GitHub:** https://github.com/crazylin/android-ethernet-config  
- **Workflow:** `.github/workflows/android-build.yml` — `assembleDebug` + unit tests; APK artifact `app-debug`.

---

## Related documentation

| Document | Contents |
|----------|----------|
| [docs/AIDL_INTERFACE.md](docs/AIDL_INTERFACE.md) | Bliss-compatible AIDL and `service call` reference |
| [system_libs/README.md](system_libs/README.md) | Client library / stub integration |
| [.kiro/specs/android-ethernet-config/design.md](.kiro/specs/android-ethernet-config/design.md) | Internal MVVM design (reference) |
