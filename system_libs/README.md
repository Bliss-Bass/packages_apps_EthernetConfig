# Bliss Ethernet AIDL client library

Full API reference: **[docs/AIDL_INTERFACE.md](../docs/AIDL_INTERFACE.md)**

Third-party apps can integrate with the Ethernet Config service using the same layout as
[Bliss Ethernet Manager](https://docs.blisscolabs.dev/applications/blissethernetmanager/#bliss-ethernet-manager-aidl-interface):

1. Copy the AIDL files from `app/src/main/aidl/org/blissos/ethernet/` into your project.
2. Enable AIDL in your app module (`buildFeatures { aidl = true }`).
3. Copy `BlissEthernetManager.kt` and `BlissEthernetAssignment.kt` from `app/src/main/java/org/blissos/ethernet/`.
4. Declare `uses-permission` for `org.blissos.ethernet.permission.ACCESS_ETHERNET_MANAGER` and obtain the grant via platform signing, priv-app whitelist, or add your package to `bliss_ethernet_authorized_packages` in the server app.

Alternatively, after building this project, package the generated AIDL stubs into a JAR and use:

```gradle
implementation fileTree(dir: 'system_libs/', include: ['*.jar'])
```
