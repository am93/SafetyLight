package org.brlog.safetylight.parse;

import java.util.Locale;
import java.util.Optional;

import org.brlog.safetylight.model.ServerRef;

/**
 * Hand-written single-pass parser (no regular expressions) for {@code host:port@package/assetPath}.
 *
 * <p>VERIFIED from one real sample only (flow editor): {@code dev-is.example.test:6555@MyPackage/my.ns.pub:getThing}.
 * Everything that does not match is simply "no server": other editors, other tooltip formats, garbage.
 */
public final class TooltipParser {
    /** Inputs longer than this are rejected without being scanned. */
    public static final int MAX_LENGTH = 1024;
    /** Window titles are scanned token by token up to this length. */
    public static final int MAX_TITLE_LENGTH = 4096;

    private TooltipParser() {
    }

    /**
     * Only the first line of {@code s} is parsed (a multi-line tooltip must not hide the server reference); the length
     * cap applies to that line.
     *
     * @return the server reference, or empty when it is not of the expected form
     */
    public static Optional<ServerRef> parse(String s) {
        String line = firstLine(s);
        if (line == null) {
            return Optional.empty();
        }
        s = line;
        int n = s.length();
        if (n == 0) {
            return Optional.empty();
        }
        for (int k = 0; k < n; k++) {
            char c = s.charAt(k);
            if (c < 0x20 || c == 0x7f || (c >= 0x80 && c <= 0x9f)) {
                return Optional.empty();
            }
        }
        int i;
        String host;
        if (s.charAt(0) == '[') {
            int close = s.indexOf(']');
            if (close < 0 || !validIpv6(s, 1, close)) {
                return Optional.empty();
            }
            host = s.substring(0, close + 1);
            i = close + 1;
        } else {
            int colon = s.indexOf(':');
            if (colon <= 0 || !validDnsOrIpv4(s, 0, colon)) {
                return Optional.empty();
            }
            host = s.substring(0, colon);
            i = colon;
        }
        if (i >= n || s.charAt(i) != ':') {
            return Optional.empty();
        }
        i++;
        int port = 0;
        int digits = 0;
        while (i < n) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') {
                break;
            }
            port = port * 10 + (c - '0');
            if (++digits > 5) {
                return Optional.empty();
            }
            i++;
        }
        if (digits == 0 || port < 1 || port > 65535) {
            return Optional.empty();
        }
        if (i >= n || s.charAt(i) != '@') {
            return Optional.empty();
        }
        i++;
        if (i >= n) {
            return Optional.empty();
        }
        int slash = s.indexOf('/', i);
        String pkg = slash < 0 ? s.substring(i) : s.substring(i, slash);
        String asset = slash < 0 ? "" : s.substring(slash + 1);
        if (pkg.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new ServerRef(host.toLowerCase(Locale.ROOT), port, pkg, asset));
    }

    /**
     * Finds the first whitespace-separated token of a window title that parses as a server reference (secondary
     * source; the title format is user-reported and UNVERIFIED).
     */
    public static Optional<ServerRef> parseFromTitle(String title) {
        if (title == null || title.length() > MAX_TITLE_LENGTH) {
            return Optional.empty();
        }
        int n = title.length();
        int i = 0;
        while (i < n) {
            while (i < n && Character.isWhitespace(title.charAt(i))) {
                i++;
            }
            int start = i;
            boolean at = false;
            while (i < n && !Character.isWhitespace(title.charAt(i))) {
                if (title.charAt(i) == '@') {
                    at = true;
                }
                i++;
            }
            if (at && i > start) {
                Optional<ServerRef> r = parse(title.substring(start, i));
                if (r.isPresent()) {
                    return r;
                }
            }
        }
        return Optional.empty();
    }

    /**
     * @return the text up to the first line break (CR or LF), or null when the input is null or the first line is
     *         longer than {@link #MAX_LENGTH}
     */
    private static String firstLine(String s) {
        if (s == null) {
            return null;
        }
        int n = s.length();
        int limit = Math.min(n, MAX_LENGTH + 1);
        for (int k = 0; k < limit; k++) {
            char c = s.charAt(k);
            if (c == '\n' || c == '\r') {
                return s.substring(0, k);
            }
        }
        return n > MAX_LENGTH ? null : s;
    }

    /**
     * @return true when the first line of {@code s} contains '@' (the marker of a server asset tooltip), whether or not
     *         it can be parsed
     */
    public static boolean looksLikeServerAsset(String s) {
        if (s == null) {
            return false;
        }
        int limit = Math.min(s.length(), MAX_LENGTH);
        for (int k = 0; k < limit; k++) {
            char c = s.charAt(k);
            if (c == '\n' || c == '\r') {
                return false;
            }
            if (c == '@') {
                return true;
            }
        }
        return false;
    }

    /** @return normalized lower-case {@code host:port}, or null if {@code s} is not a valid host:port pair */
    public static String normalizeHostPort(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        int n = t.length();
        int colon;
        if (n > 0 && t.charAt(0) == '[') {
            int close = t.indexOf(']');
            if (close < 0 || !validIpv6(t, 1, close)) {
                return null;
            }
            colon = close + 1;
        } else {
            colon = t.indexOf(':');
            if (colon <= 0 || !validDnsOrIpv4(t, 0, colon)) {
                return null;
            }
        }
        if (colon >= n || t.charAt(colon) != ':') {
            return null;
        }
        int port = 0;
        int digits = 0;
        for (int i = colon + 1; i < n; i++) {
            char c = t.charAt(i);
            if (c < '0' || c > '9' || ++digits > 5) {
                return null;
            }
            port = port * 10 + (c - '0');
        }
        if (digits == 0 || port < 1 || port > 65535) {
            return null;
        }
        return t.substring(0, colon).toLowerCase(Locale.ROOT) + ':' + port;
    }

    /** @return normalized lower-case host (no port), or null if {@code s} is not a valid host */
    public static String normalizeHost(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        int n = t.length();
        if (n == 0) {
            return null;
        }
        if (t.charAt(0) == '[') {
            return t.charAt(n - 1) == ']' && t.indexOf(']') == n - 1 && validIpv6(t, 1, n - 1)
                    ? t.toLowerCase(Locale.ROOT)
                    : null;
        }
        return validDnsOrIpv4(t, 0, n) ? t.toLowerCase(Locale.ROOT) : null;
    }

    private static boolean validDnsOrIpv4(String s, int from, int to) {
        int len = to - from;
        if (len < 1 || len > 253) {
            return false;
        }
        int labelLen = 0;
        char prev = '.';
        for (int k = from; k < to; k++) {
            char c = s.charAt(k);
            if (c == '.') {
                if (labelLen == 0 || prev == '-') {
                    return false;
                }
                labelLen = 0;
            } else if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_') {
                labelLen++;
            } else if (c == '-') {
                if (labelLen == 0) {
                    return false;
                }
                labelLen++;
            } else {
                return false;
            }
            if (labelLen > 63) {
                return false;
            }
            prev = c;
        }
        return labelLen > 0 && prev != '-';
    }

    /** Plausibility check of the text between the brackets: hex digits, ':' and '.', at least two colons. */
    private static boolean validIpv6(String s, int from, int to) {
        int len = to - from;
        if (len < 2 || len > 45) {
            return false;
        }
        int colons = 0;
        int run = 0;
        for (int k = from; k < to; k++) {
            char c = s.charAt(k);
            if (c == ':') {
                colons++;
                run++;
                if (run > 2) {
                    return false;
                }
            } else {
                run = 0;
                boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
                if (!hex && c != '.') {
                    return false;
                }
            }
        }
        return colons >= 2;
    }
}
