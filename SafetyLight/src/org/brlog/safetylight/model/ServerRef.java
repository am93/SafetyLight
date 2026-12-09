package org.brlog.safetylight.model;

import java.util.Locale;
import java.util.Objects;

/**
 * Immutable reference to an Integration Server asset as found in an editor tooltip:
 * {@code <host>:<port>@<package>/<assetPath>}.
 *
 * @param host lower-case host (DNS name, IPv4 or bracketed IPv6 literal)
 * @param port 1..65535
 * @param packageName package name (never empty)
 * @param assetPath namespace path and name after the first '/', may be empty
 */
public record ServerRef(String host, int port, String packageName, String assetPath) {
    public ServerRef {
        Objects.requireNonNull(host, "host");
        Objects.requireNonNull(packageName, "packageName");
        Objects.requireNonNull(assetPath, "assetPath");
        host = host.toLowerCase(Locale.ROOT);
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("port out of range");
        }
    }

    /** @return {@code host:port}, the key used by the mapping rules */
    public String hostPort() {
        return host + ':' + port;
    }
}
