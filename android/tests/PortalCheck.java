package local.codexlink.universal;

import java.util.concurrent.atomic.AtomicReference;

/** Offline policy tests using documentation addresses only. No network access. */
public final class PortalCheck {
    private static int checks;
    private static void check(boolean value, String name) {
        checks++;
        if (!value) throw new AssertionError(name);
    }
    private static void normalized(String input, String expected) {
        String actual = Portal.normalize(input);
        check(expected == null ? actual == null : expected.equals(actual), "normalize: " + input + " => " + actual);
    }

    public static void main(String[] args) throws InterruptedException {
        check(Portal.homeUrl() == null, "initial configuration is empty");
        check(!Portal.local("https://console.example/"), "unconfigured is not local");
        check(!Portal.home("https://console.example/"), "unconfigured has no home");
        check(!Portal.download("https://console.example/api/fs/raw?path=sample.pdf"), "unconfigured cannot download");

        normalized("HTTP://Node.Example.TS.NET:80", "http://node.example.ts.net/");
        normalized(" http://node.example.ts.net:8788/ ", "http://node.example.ts.net:8788/");
        normalized("https://CONSOLE.example:443/", "https://console.example/");
        normalized("https://console.example:9443", "https://console.example:9443/");
        normalized("https://192.0.2.10:443", "https://192.0.2.10/");
        normalized("https://198.51.100.7:1/", "https://198.51.100.7:1/");
        normalized("https://203.0.113.8:65535/", "https://203.0.113.8:65535/");
        normalized("https://xn--example-9za.example/", "https://xn--example-9za.example/");
        for (String bad : new String[] {
            null, "", " ", "console.example", "//console.example", "ftp://console.example/",
            "http://ts.net/", "http://console.example/", "http://192.0.2.10/",
            "http://node.ts.net.evil.example/", "http://node..ts.net/", "http://node.ts.net./",
            "https://console.example/path", "https://console.example/index.html", "https://console.example//",
            "https://console.example/.", "https://console.example/%2f", "https://console.example/?", "https://console.example/?x=1",
            "https://console.example/#", "https://console.example/#section", "https://user@console.example/", "https://@console.example/",
            "https://console.example\\@other.example/", "https://console.example:0/", "https://console.example:65536/",
            "https://console.example:-1/", "https://console.example:+443/", "https://console.example:/", "https://console.example:999999999999999999/",
            "https://console.example:abc/", "https://console.example\n/", "https://console.example\t/", "https://console.example /",
            "https://127.1/", "https://2130706433/", "https://0177.0.0.1/", "https://0x7f000001/",
            "https://256.0.0.1/", "https://192.0.2.001/", "https://localhost/", "https://-node.example/",
            "https://node_.example/", "https://node..example/", "https://example.123/", "https://[2001:db8::1]/",
            "https://%63onsole.example/", "https://node.example./"
        }) normalized(bad, null);

        check(Portal.configure("https://console.example:443"), "configure HTTPS");
        check("https://console.example/".equals(Portal.homeUrl()), "canonical current home");
        check(!Portal.configure("http://192.0.2.10/"), "invalid replacement refused");
        check("https://console.example/".equals(Portal.homeUrl()), "failed replacement preserves current origin");
        check(Portal.local("https://CONSOLE.example:443/assets/app.js?version=1"), "equivalent canonical origin");
        check(!Portal.local("http://console.example/assets/app.js"), "scheme boundary");
        check(!Portal.local("https://console.example:444/assets/app.js"), "port boundary");
        check(!Portal.local("https://console.example.evil.example/"), "hostname boundary");
        check(!Portal.local("https://console.example@other.example/"), "userinfo boundary");
        check(Portal.home("https://console.example/index.html"), "original home document allowed");
        check(!Portal.home("https://console.example/?x=1"), "home query refused");
        check(!Portal.home("https://console.example/#x"), "home fragment refused");
        check(!Portal.home("https://console.example/other"), "other main-frame document refused");
        check(Portal.download("https://console.example/api/fs/raw?path=%2Fsample%20file.pdf"), "explicit original-file download");
        check(!Portal.download("https://console.example/api/fs/raw?path="), "empty download refused");
        check(!Portal.download("https://console.example/api/fs/raw?path=a&extra=b"), "extra download query refused");
        check(!Portal.download("https://console.example/api/fs/raw?other=a"), "wrong download query refused");
        check(!Portal.download("https://console.example/api/fs/raw?path=a#x"), "download fragment refused");
        check(!Portal.download("https://other.example/api/fs/raw?path=a"), "cross-origin download refused");
        check(!Portal.download("https://console.example/api/fs/%72aw?path=a"), "encoded endpoint refused");
        check(Portal.external("https://other.example/paper?x=1#section"), "external HTTPS link");
        check(Portal.external("http://other.example/paper"), "external browser retains original HTTP-link policy");
        check(!Portal.external("https://console.example/assets/app.js"), "local link is not external");
        check(!Portal.external("javascript:alert(1)"), "active external scheme refused");
        check(!Portal.external("https://user@other.example/"), "external credentials refused");

        final String a = "http://node.example.ts.net:8788/";
        final String b = "https://console.example:9443/";
        check(Portal.configure(a), "initial concurrent origin");
        final AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        Thread writer = new Thread(new Runnable() {
            @Override public void run() {
                for (int i = 0; i < 5000; i++) {
                    if (!Portal.configure((i & 1) == 0 ? a : b)) failure.set(new AssertionError("valid concurrent configure failed"));
                }
            }
        });
        Thread reader = new Thread(new Runnable() {
            @Override public void run() {
                for (int i = 0; i < 5000; i++) {
                    String current = Portal.homeUrl();
                    if (!a.equals(current) && !b.equals(current)) failure.set(new AssertionError("torn home URL"));
                    if (Portal.local("http://node.example.ts.net:9443/") || Portal.local("https://console.example:8788/")) failure.set(new AssertionError("torn origin state"));
                }
            }
        });
        writer.start(); reader.start(); writer.join(); reader.join();
        check(failure.get() == null, "atomic origin replacement: " + failure.get());
        System.out.println("PortalCheck passed: " + checks + " checks; 5000 concurrent origin updates; no network.");
    }
}
