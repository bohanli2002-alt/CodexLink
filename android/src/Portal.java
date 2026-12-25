package local.codexlink.universal;

import java.net.URI;
import java.util.Locale;

/** Syntax and origin policy only. WebView must still validate HTTPS certificates. */
final class Portal {
    private Portal() {}
    private static volatile Origin current;

    private static final class Origin {
        final String scheme, host, root;
        final int port;
        Origin(String scheme, String host, int port) {
            this.scheme = scheme;
            this.host = host;
            this.port = port;
            int standard = "https".equals(scheme) ? 443 : 80;
            this.root = scheme + "://" + host + (port == standard ? "" : ":" + port) + "/";
        }
        boolean matches(Origin other) {
            return port == other.port && scheme.equals(other.scheme) && host.equals(other.host);
        }
    }

    private static final class Parsed {
        final URI uri;
        final Origin origin;
        Parsed(URI uri, Origin origin) { this.uri = uri; this.origin = origin; }
    }

    private static boolean standardHost(String host) {
        if (host.length() > 253 || host.endsWith(".") || host.indexOf('.') < 0) return false;
        if (host.matches("[0-9.]+")) {
            String[] parts = host.split("\\.", -1);
            if (parts.length != 4) return false;
            for (String part : parts) {
                if (part.isEmpty() || part.length() > 3 || (part.length() > 1 && part.charAt(0) == '0')) return false;
                if (Integer.parseInt(part) > 255) return false;
            }
            return true;
        }
        String[] labels = host.split("\\.", -1);
        for (String label : labels) {
            if (label.isEmpty() || label.length() > 63 || !label.matches("[a-z0-9](?:[a-z0-9-]*[a-z0-9])?")) return false;
        }
        // A numeric final label is subject to browser IPv4 reinterpretation.
        return labels[labels.length - 1].matches(".*[a-z].*");
    }

    private static Parsed parse(String value) {
        if (value == null || value.indexOf('\\') >= 0) return null;
        for (int index = 0; index < value.length(); index++) {
            char c = value.charAt(index);
            if (c <= 0x20 || c == 0x7f) return null;
        }
        try {
            URI uri = URI.create(value);
            if (uri.isOpaque() || uri.getRawUserInfo() != null || uri.getHost() == null) return null;
            String scheme = uri.getScheme();
            if (scheme == null) return null;
            scheme = scheme.toLowerCase(Locale.ROOT);
            if (!"http".equals(scheme) && !"https".equals(scheme)) return null;
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            if (!standardHost(host)) return null;
            String authority = uri.getRawAuthority();
            int colon = authority.lastIndexOf(':');
            int port = "https".equals(scheme) ? 443 : 80;
            if (colon >= 0) {
                String digits = authority.substring(colon + 1);
                if (digits.isEmpty() || !digits.matches("[0-9]+") || !authority.substring(0, colon).equalsIgnoreCase(host)) return null;
                port = Integer.parseInt(digits);
                if (port < 1 || port > 65535 || uri.getPort() != port) return null;
            } else if (!authority.equalsIgnoreCase(host)) return null;
            return new Parsed(uri, new Origin(scheme, host, port));
        } catch (IllegalArgumentException e) { return null; }
    }

    static String normalize(String input) {
        if (input == null) return null;
        // Ordinary surrounding spaces from a pasted address are harmless;
        // controls, including newlines and tabs, are never accepted.
        for (int index = 0; index < input.length(); index++) if (input.charAt(index) < 0x20 || input.charAt(index) == 0x7f) return null;
        Parsed parsed = parse(input.trim());
        if (parsed == null) return null;
        URI uri = parsed.uri;
        String pathname = uri.getRawPath();
        if (!("".equals(pathname) || "/".equals(pathname)) || uri.getRawQuery() != null || uri.getRawFragment() != null) return null;
        if ("http".equals(parsed.origin.scheme) && !parsed.origin.host.endsWith(".ts.net")) return null;
        return parsed.origin.root;
    }

    static boolean configure(String input) {
        String normalized = normalize(input);
        if (normalized == null) return false;
        current = parse(normalized).origin;
        return true;
    }

    static String homeUrl() {
        Origin snapshot = current;
        return snapshot == null ? null : snapshot.root;
    }

    static boolean local(String value) {
        Origin snapshot = current;
        Parsed parsed = parse(value);
        return snapshot != null && parsed != null && snapshot.matches(parsed.origin);
    }

    static boolean home(String value) {
        Origin snapshot = current;
        Parsed parsed = parse(value);
        if (snapshot == null || parsed == null || !snapshot.matches(parsed.origin)) return false;
        URI uri = parsed.uri;
        return ("/".equals(uri.getRawPath()) || "".equals(uri.getRawPath()) || "/index.html".equals(uri.getRawPath()))
            && uri.getRawQuery() == null && uri.getRawFragment() == null;
    }

    static boolean download(String value) {
        Origin snapshot = current;
        Parsed parsed = parse(value);
        if (snapshot == null || parsed == null || !snapshot.matches(parsed.origin)) return false;
        URI uri = parsed.uri;
        return "/api/fs/raw".equals(uri.getRawPath()) && uri.getRawFragment() == null
            && uri.getRawQuery() != null && uri.getRawQuery().startsWith("path=")
            && uri.getRawQuery().length() > 5 && uri.getRawQuery().indexOf('&') < 0;
    }

    static boolean external(String value) {
        Parsed parsed = parse(value);
        Origin snapshot = current;
        return parsed != null && (snapshot == null || !snapshot.matches(parsed.origin));
    }
}
