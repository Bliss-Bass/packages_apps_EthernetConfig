# Bliss Ethernet AIDL client library

Full API reference: **[docs/AIDL_INTERFACE.md](../docs/AIDL_INTERFACE.md)**  
Product docs copy: **[Documentation/applications/EthernetConfig/](../../../../Documentation/applications/EthernetConfig/AIDL_INTERFACE.md)**

## JAR

`bliss-ethernet-framework.jar` contains:

- `org.blissos.ethernet.IBlissEthernet` / `IBlissEthernetServiceListener` (AIDL stubs)
- `org.blissos.ethernet.BlissEthernetManager`
- `org.blissos.ethernet.BlissEthernetAssignment` (canonical `0/1/2` + legacy helpers)

```gradle
implementation fileTree(dir: 'system_libs/', include: ['*.jar'])
```

Also available under `Documentation/applications/EthernetConfig/system_libs/`.

## Alternative (AIDL sources)

1. Copy AIDL from `app/src/main/aidl/org/blissos/ethernet/`.
2. Enable `buildFeatures { aidl = true }`.
3. Copy `BlissEthernetManager.kt` and `BlissEthernetAssignment.kt`.
4. Declare `uses-permission` for `org.blissos.ethernet.permission.ACCESS_ETHERNET_MANAGER`.

## Assignment enum migration

| Meaning | Legacy JAR | Current |
|---------|------------|---------|
| UNASSIGNED | -1 | 0 |
| DHCP | 0 | 1 |
| STATIC | 1 | 2 |

Use `BlissEthernetAssignment.fromLegacy(legacyValue)` when porting old clients.
