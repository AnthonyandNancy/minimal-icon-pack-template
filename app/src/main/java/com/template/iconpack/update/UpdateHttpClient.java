package com.template.iconpack.update;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

public final class UpdateHttpClient {
    public static final class Response {
        private final int status;
        private final Map<String, String> headers;
        private final byte[] body;

        Response(int status, Map<String, String> headers, byte[] body) {
            this.status = status;
            this.headers = headers;
            this.body = body;
        }

        public int getStatus() { return status; }
        public Map<String, String> getHeaders() { return headers; }
        public byte[] getBody() { return body; }
        public String getBodyText() {
            return new String(body, StandardCharsets.UTF_8);
        }
    }

    private final UpdateStateStore stateStore;

    public UpdateHttpClient(UpdateStateStore stateStore) {
        this.stateStore = stateStore;
    }

    public Response get(String url, Map<String, String> headers, int maxBytes)
            throws UpdateException {
        UpdateStateStore.HttpCacheEntry cached =
                stateStore == null ? null : stateStore.getHttpCache(url);
        LinkedHashMap<String, String> requestHeaders = new LinkedHashMap<>();
        if (headers != null) requestHeaders.putAll(headers);
        if (cached != null) {
            if (!cached.etag.isEmpty()) requestHeaders.put("If-None-Match", cached.etag);
            if (!cached.lastModified.isEmpty()) {
                requestHeaders.put("If-Modified-Since", cached.lastModified);
            }
        }
        Response response = request(url, requestHeaders, maxBytes);
        if (response.status == 304 && cached != null) {
            return new Response(200, response.headers, cached.body);
        }
        if (response.status >= 200 && response.status < 300 && stateStore != null) {
            stateStore.saveHttpCache(
                    url,
                    response.headers.get("etag"),
                    response.headers.get("last-modified"),
                    response.body
            );
        }
        return response;
    }

    public Response head(String url, Map<String, String> headers) throws UpdateException {
        return request(
                "HEAD",
                requireHttps(url),
                headers == null ? Collections.emptyMap() : headers,
                0
        );
    }

    private Response request(String initialUrl, Map<String, String> headers, int maxBytes)
            throws UpdateException {
        return request("GET", initialUrl, headers, maxBytes);
    }

    private Response request(String method, String initialUrl,
                             Map<String, String> headers, int maxBytes)
            throws UpdateException {
        String current = requireHttps(initialUrl);
        for (int redirect = 0; redirect <= 5; redirect++) {
            HttpURLConnection connection = null;
            try {
                URL url = new URL(current);
                connection = (HttpURLConnection) url.openConnection();
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(30000);
                connection.setRequestMethod(method);
                connection.setRequestProperty("User-Agent", "IconPackTemplate");
                for (Map.Entry<String, String> header : headers.entrySet()) {
                    connection.setRequestProperty(header.getKey(), header.getValue());
                }
                int status = connection.getResponseCode();
                Map<String, String> responseHeaders = new LinkedHashMap<>();
                for (Map.Entry<String, java.util.List<String>> entry :
                        connection.getHeaderFields().entrySet()) {
                    if (entry.getKey() == null || entry.getValue() == null ||
                            entry.getValue().isEmpty()) continue;
                    responseHeaders.put(
                            entry.getKey().toLowerCase(Locale.US),
                            entry.getValue().get(0)
                    );
                }
                if (status == 301 || status == 302 || status == 303 ||
                        status == 307 || status == 308) {
                    String location = responseHeaders.get("location");
                    if (location == null || redirect == 5) {
                        throw new UpdateException("https", "下载重定向无效");
                    }
                    current = new URL(new URL(current), location).toString();
                    current = requireHttps(current);
                    continue;
                }
                if ("HEAD".equals(method)) {
                    return new Response(status, responseHeaders, new byte[0]);
                }
                InputStream stream = status >= 400
                        ? connection.getErrorStream()
                        : connection.getInputStream();
                byte[] body = stream == null ? new byte[0] : readLimited(stream, maxBytes);
                return new Response(status, responseHeaders, body);
            } catch (UpdateException error) {
                throw error;
            } catch (IOException error) {
                throw new UpdateException("network", "网络请求失败", error);
            } finally {
                if (connection != null) connection.disconnect();
            }
        }
        throw new UpdateException("https", "下载重定向过多");
    }

    public static byte[] readLimited(InputStream input, int maxBytes)
            throws IOException, UpdateException {
        try (InputStream stream = input;
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int count;
            while ((count = stream.read(buffer)) != -1) {
                total += count;
                if (total > maxBytes) {
                    throw new UpdateException("limit", "网络响应超过大小限制");
                }
                output.write(buffer, 0, count);
            }
            return output.toByteArray();
        }
    }

    public static String requireHttps(String value) throws UpdateException {
        try {
            URI uri = URI.create(value);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
                throw new UpdateException("https", "更新请求只允许 HTTPS");
            }
            return uri.toString();
        } catch (IllegalArgumentException error) {
            throw new UpdateException("https", "更新地址无效", error);
        }
    }
}
