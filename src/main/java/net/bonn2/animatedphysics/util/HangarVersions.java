package net.bonn2.animatedphysics.util;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.regex.Pattern;

/**
 * Looks up this fork's releases on Hangar.
 */
final class HangarVersions {

    private static final String LATEST =
            "https://hangar.papermc.io/api/v1/projects/AnimatedPhysics-Reborn/latestrelease";
    private static final String PAGE = "https://hangar.papermc.io/MRSalguod/AnimatedPhysics-Reborn/versions/";

    private static final Pattern VERSION = Pattern.compile("\\d{1,6}(\\.\\d{1,6}){0,3}");
    private static final Duration TIMEOUT = Duration.ofSeconds(15);

    private HangarVersions() {
    }

    /**
     * Waits for the network, so never call this on the main thread.
     */
    static String latestRelease() throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(LATEST))
                .timeout(TIMEOUT)
                .header("User-Agent", "MRSalguod/AnimatedPhysics-Reborn")
                .build();
        HttpResponse<String> response = HttpClient.newBuilder().connectTimeout(TIMEOUT).build()
                .send(request, HttpResponse.BodyHandlers.ofString());
        String version = response.body().trim();
        if (response.statusCode() != 200 || !VERSION.matcher(version).matches())
            throw new IOException("unexpected answer from Hangar (status " + response.statusCode() + ")");
        return version;
    }

    static String page(String version) {
        return PAGE + version;
    }

    /**
     * Compares versions such as 1.2 and 1.10.1 number by number. False if either is not in that form.
     */
    static boolean isNewer(String candidate, String current) {
        if (!VERSION.matcher(candidate).matches() || !VERSION.matcher(current).matches()) return false;
        String[] a = candidate.split("\\.");
        String[] b = current.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int left = i < a.length ? Integer.parseInt(a[i]) : 0;
            int right = i < b.length ? Integer.parseInt(b[i]) : 0;
            if (left != right) return left > right;
        }
        return false;
    }
}
