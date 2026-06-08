# Ethernet Config Product Configuration
PRODUCT_PACKAGES += \
    EthernetConfig \
    start-bliss-ethernet

# Copy permissions and init rc to system_ext (matching the app's partition)
# Adjust the source path if you place the project in a different directory (e.g. packages/apps/EthernetConfig)
PRODUCT_COPY_FILES += \
    packages/apps/EthernetConfig/magisk-module/system/etc/permissions/privapp-permissions-ethernetconfig.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/permissions/privapp-permissions-ethernetconfig.xml \
    packages/apps/EthernetConfig/init/ethernet_config.rc:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/init/ethernet_config.rc
