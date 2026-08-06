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

    /**
     * Start ethernet tethering with optional static IPv4 pair.
     * Empty localIpv4/clientIpv4 use product defaults (192.168.10.1/24 + 192.168.10.2/24).
     * Non-empty values must be ip/prefix strings in the same prefix.
     */
    void startEthernetTethering(String localIpv4, String clientIpv4);
    void stopEthernetTethering();
    boolean isEthernetTetheringActive();
    String getEthernetTetherLocalIpv4();
    String getEthernetTetherClientIpv4();
}
