package com.desgraciamon.network;

import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Applies JVM networking defaults before WaterMedia/WaterFrames initialize sockets or DNS lookups,
 * preventing IPv6 routing stalls and short default timeouts ("Connection timed out") for affected players.
 */
public final class WaterFramesNetworkFixPreLaunch implements PreLaunchEntrypoint {
    private static final Logger LOGGER = LoggerFactory.getLogger("desgraciamon4-network");

    @Override
    public void onPreLaunch() {
        setIfUnset("java.net.preferIPv4Stack", "true");
        setIfUnset("java.net.preferIPv6Addresses", "false");
        setIfUnset("sun.net.client.defaultConnectTimeout", "30000");
        setIfUnset("sun.net.client.defaultReadTimeout", "45000");
        setIfUnset("http.keepAlive", "true");
        LOGGER.info(
            "Applied WaterFrames/WaterMedia network defaults (preferIPv4Stack={}, connectTimeout={}ms, readTimeout={}ms)",
            System.getProperty("java.net.preferIPv4Stack"),
            System.getProperty("sun.net.client.defaultConnectTimeout"),
            System.getProperty("sun.net.client.defaultReadTimeout")
        );
    }

    private static void setIfUnset(String key, String value) {
        if (System.getProperty(key) == null) {
            System.setProperty(key, value);
        }
    }
}
