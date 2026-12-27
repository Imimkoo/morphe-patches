package app.morphe.extension.youtube.patches.adult;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Bounded HTTPS client. Redirects are followed only inside the explicitly approved provider domain.
 * No cookies, credentials, challenge solvers or cross-site redirects are used.
 */
final class AdultSourceHttp {
    static final class Response {
        final int status;
        final String body;
        final String finalUrl;

        Response(int status, String body, String finalUrl) {
            this.status = status;
            this.body = body;
            this.finalUrl = finalUrl;
        }
    }

    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private static final int MAX_REDIRECTS = 3;

    private AdultSourceHttp() {}

    static Response get(String address, String allowedDomain, String referer) throws Exception {
        String current = address;
        for (int redirectCount = 0; redirectCount <= MAX_REDIRECTS; redirectCount++) {
            URL url = new URL(current);
            if (!"https".equalsIgnoreCase(url.getProtocol())
                    || !hostMatches(url.getHost(), allowedDomain)) {
                throw new IllegalArgumentException("Request host is not an approved HTTPS source");
            }

            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(10000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 "
                            + "(KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36");
            connection.setRequestProperty("Accept", "text/html,application/json;q=0.9,*/*;q=0.5");
            if (referer != null && referer.startsWith("https://")) {
                connection.setRequestProperty("Referer", referer);
            }

            try {
                int status = connection.getResponseCode();
                if (status == HttpURLConnection.HTTP_MOVED_PERM
                        || status == HttpURLConnection.HTTP_MOVED_TEMP
                        || status == HttpURLConnection.HTTP_SEE_OTHER
                        || status == 307 || status == 308) {
                    String location = connection.getHeaderField("Location");
                    if (location == null || location.trim().isEmpty()
                            || redirectCount == MAX_REDIRECTS) {
                        throw new IllegalStateException("Provider redirect limit reached");
                    }
                    URL redirected = new URL(url, location);
                    if (!"https".equalsIgnoreCase(redirected.getProtocol())
                            || !hostMatches(redirected.getHost(), allowedDomain)) {
                        throw new IllegalStateException("Cross-site provider redirect was blocked");
                    }
                    current = redirected.toString();
                    continue;
                }

                InputStream stream = status >= 400
                        ? connection.getErrorStream() : connection.getInputStream();
                String body = stream == null ? "" : read(stream);
                return new Response(status, body, url.toString());
            } finally {
                connection.disconnect();
            }
        }

        throw new IllegalStateException("Provider redirect limit reached");
    }

    /**
     * Sends a small URL-encoded form to an approved provider endpoint. No cookies, credentials,
     * challenge solving or cross-domain redirects are used.
     */
    static Response postForm(String address, String allowedDomain, String referer,
                             String formBody) throws Exception {
        URL url = new URL(address);
        if (!"https".equalsIgnoreCase(url.getProtocol())
                || !hostMatches(url.getHost(), allowedDomain)) {
            throw new IllegalArgumentException("Request host is not an approved HTTPS source");
        }
        if (formBody == null || formBody.length() > 8192) {
            throw new IllegalArgumentException("Provider form body is invalid");
        }

        byte[] body = formBody.getBytes(StandardCharsets.UTF_8);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(10000);
        connection.setInstanceFollowRedirects(false);
        connection.setDoOutput(true);
        connection.setFixedLengthStreamingMode(body.length);
        connection.setRequestProperty("User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 "
                        + "(KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36");
        connection.setRequestProperty("Accept", "application/json,text/plain,*/*;q=0.8");
        connection.setRequestProperty("Content-Type",
                "application/x-www-form-urlencoded; charset=UTF-8");
        connection.setRequestProperty("X-Requested-With", "XMLHttpRequest");
        if (referer != null && referer.startsWith("https://")) {
            connection.setRequestProperty("Referer", referer);
        }

        try {
            try (OutputStream output = connection.getOutputStream()) {
                output.write(body);
                output.flush();
            }
            int status = connection.getResponseCode();
            if (status >= 300 && status < 400) {
                throw new IllegalStateException("Cross-site or redirected provider POST was blocked");
            }
            InputStream stream = status >= 400
                    ? connection.getErrorStream() : connection.getInputStream();
            String responseBody = stream == null ? "" : read(stream);
            return new Response(status, responseBody, url.toString());
        } finally {
            connection.disconnect();
        }
    }

    private static String read(InputStream stream) throws Exception {
        try (InputStream input = stream; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            int total = 0;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > MAX_BYTES) {
                    throw new IllegalStateException("Source response exceeded 4 MB");
                }
                output.write(buffer, 0, read);
            }
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static boolean hostMatches(String host, String domain) {
        String normalizedHost = host == null ? "" : host.toLowerCase(Locale.ROOT);
        String normalizedDomain = domain == null ? "" : domain.toLowerCase(Locale.ROOT);
        return normalizedHost.equals(normalizedDomain)
                || normalizedHost.endsWith("." + normalizedDomain);
    }
}
