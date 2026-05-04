# Ethernet Config Product Configuration
PRODUCT_PACKAGES += \
    EthernetConfig

# Copy permissions to system_ext/etc/permissions (matching the app's partition)
# Adjust the source path if you place the project in a different directory (e.g. packages/apps/EthernetConfig)
PRODUCT_COPY_FILES += \
    packages/apps/EthernetConfig/magisk-module/system/etc/permissions/privapp-permissions-ethernetconfig.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/permissions/privapp-permissions-ethernetconfig.xml
