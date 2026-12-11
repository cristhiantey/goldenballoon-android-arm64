package org.goldenballoon.mobile;

import org.json.JSONObject;
import org.json.JSONArray;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.Socket;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.NoRouteToHostException;
import javax.net.ssl.SSLHandshakeException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** REST client for the room/signaling service. Network errors retain actionable details. */
final class InternetRoomApi {
    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 30000;
    private static final int MAX_RESPONSE_BYTES = 65536;
    static final String DEFAULT_SIGNALING_URL = BuildFeatures.SIGNALING_URL;
    private InternetRoomApi() {}

    interface HealthListener { void update(String message); }

    /** A non-secret, compile-time URL is a default; a non-empty user value always wins. */
    static String resolveBase(String override) {
        String value = override == null ? "" : override.trim();
        if (value.isEmpty()) value = DEFAULT_SIGNALING_URL == null ? "" : DEFAULT_SIGNALING_URL.trim();
        return value.replaceAll("/+$", "");
    }

    /** Warm a sleeping service before the user flow starts; bounded to about one minute. */
    static JSONObject awaitHealthy(String base, HealthListener listener) throws IOException, InterruptedException {
        String root = validateBase(base);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        long[] delays = {700, 1200, 2200, 3500, 5000, 6500, 8000};
        Throwable last = null;
        int attempt = 0;
        while (System.nanoTime() < deadline && attempt < 20) {
            attempt++;
            if (listener != null) listener.update(attempt == 1 ? "Comprobando señalización…" : "Despertando servidor… intento " + attempt);
            try {
                return request(root, "GET", "/health", null, 4500, 6500, false, null);
            } catch (IOException ex) {
                last = ex;
                // Parche V4.9: un 404/405 ya no aborta al instante. Ese era el
                // «se cancela de inmediato»: la URL por defecto devuelve 404
                // (despliegue ausente o antiguo) y la búsqueda moría en ~1 s.
                // Ahora se reintenta durante toda la ventana de despertar, por
                // si el servicio está desplegándose o despertando.
                long remaining = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
                if (remaining <= 0) break;
                long delay = Math.min(delays[Math.min(attempt - 1, delays.length - 1)], remaining);
                if (listener != null) listener.update("Despertando servidor… reintento " + attempt + " · " + conciseError(ex));
                Thread.sleep(delay);
            }
        }
        throw new IOException("El servidor de señalización no respondió durante 60 s. Comprueba el despliegue y su /health. " + conciseError(last));
    }

    /** One bounded request for the native one-minute matchmaking loop. No hidden long retries. */
    static JSONObject getBounded(String base, String path, int connectTimeoutMs, int readTimeoutMs) throws IOException {
        return request(validateBase(base), "GET", path, null,
            Math.max(250, Math.min(5000, connectTimeoutMs)),
            Math.max(250, Math.min(5000, readTimeoutMs)), true, null);
    }

    /** One bounded POST. The caller owns the overall search deadline and retry policy. */
    static JSONObject postBounded(String base, String path, JSONObject payload,
                                  int connectTimeoutMs, int readTimeoutMs) throws IOException {
        return postBounded(base, path, payload, connectTimeoutMs, readTimeoutMs,
            java.util.UUID.randomUUID().toString());
    }

    /** Stable key for a logical request whose first response may be lost. */
    static JSONObject postBounded(String base, String path, JSONObject payload,
                                  int connectTimeoutMs, int readTimeoutMs, String idempotencyKey) throws IOException {
        String key = idempotencyKey == null || idempotencyKey.trim().isEmpty()
            ? java.util.UUID.randomUUID().toString() : idempotencyKey.trim();
        return request(validateBase(base), "POST", path, payload == null ? new JSONObject() : payload,
            Math.max(250, Math.min(5000, connectTimeoutMs)),
            Math.max(250, Math.min(5000, readTimeoutMs)), true, key);
    }

    static JSONObject post(String base, String path, JSONObject payload) throws IOException {
        String root = validateBase(base);
        IOException last = null;
        // Reuse the same idempotency key across transport retries so a lost response
        // cannot create duplicate rooms or duplicate room memberships.
        final String idempotencyKey = java.util.UUID.randomUUID().toString();
        for (int attempt = 1; attempt <= 3; attempt++) {
            try { return request(root, "POST", path, payload == null ? new JSONObject() : payload, CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS, true, idempotencyKey); }
            catch (IOException ex) {
                last = ex;
                if (ex instanceof HttpStatusException) {
                    int status = ((HttpStatusException)ex).status;
                    if (status < 500 || status > 599) throw ex;
                }
                if (attempt == 3) break;
                sleepRetry(attempt, ex);
            }
        }
        throw new IOException("Falló la petición POST " + path + " tras 3 intentos. " + conciseError(last), last);
    }

    static JSONObject get(String base, String path) throws IOException {
        String root = validateBase(base);
        IOException last = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            try { return request(root, "GET", path, null, CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS, true, null); }
            catch (IOException ex) {
                last = ex;
                if (ex instanceof HttpStatusException) {
                    int status = ((HttpStatusException)ex).status;
                    if (status < 500 || status > 599) throw ex;
                }
                if (attempt == 3) break;
                sleepRetry(attempt, ex);
            }
        }
        throw new IOException("Falló la petición GET " + path + " tras 3 intentos. " + conciseError(last), last);
    }

    private static void sleepRetry(int attempt, IOException cause) throws IOException {
        try { Thread.sleep(attempt == 1 ? 600L : 1400L); }
        catch (InterruptedException ex) { Thread.currentThread().interrupt(); throw new IOException("Petición cancelada durante el reintento.", ex); }
    }

    private static String validateBase(String base) throws IOException {
        String root = base == null ? "" : base.trim().replaceAll("/+$", "");
        if (root.isEmpty()) throw new IOException("No hay URL de señalización configurada. Establece GB_SIGNALING_URL al compilar o introduce la URL HTTPS del servidor.");
        try {
            URL u = new URL(root);
            String scheme = u.getProtocol() == null ? "" : u.getProtocol().toLowerCase(java.util.Locale.ROOT);
            String host = u.getHost() == null ? "" : u.getHost().toLowerCase(java.util.Locale.ROOT);
            if (host.isEmpty() || u.getUserInfo() != null || u.getQuery() != null || u.getRef() != null)
                throw new IOException("La URL de señalización debe ser una URL base sin usuario, query ni fragmento.");
            boolean local = host.equals("localhost") || host.equals("::1") || host.equals("[::1]");
            String[] octets = host.split("\\.");
            if (octets.length == 4) {
                try {
                    int a=Integer.parseInt(octets[0]), b=Integer.parseInt(octets[1]), c=Integer.parseInt(octets[2]), d=Integer.parseInt(octets[3]);
                    boolean ipv4=a>=0&&a<=255&&b>=0&&b<=255&&c>=0&&c<=255&&d>=0&&d<=255;
                    if (ipv4) local = local || a==10 || (a==192&&b==168) || (a==172&&b>=16&&b<=31) || (a==127);
                } catch (NumberFormatException ignored) {}
            }
            if (!"https".equals(scheme) && !("http".equals(scheme) && local))
                throw new IOException("La URL pública debe usar HTTPS. HTTP solo se permite en localhost o una IP privada RFC1918/LAN.");
            if (u.getPort() > 65535) throw new IOException("El puerto de señalización no es válido.");
        } catch (IOException e) { throw e; }
        catch (Exception e) { throw new IOException("URL de señalización no válida: " + e.getMessage(), e); }
        return root;
    }

    private static JSONObject request(String root, String method, String path, JSONObject payload,
                                      int connectTimeout, int readTimeout, boolean includeErrorBody,
                                      String idempotencyKey) throws IOException {
        HttpURLConnection c = null;
        try {
            URL url = new URL(root + path);
            c = (HttpURLConnection)url.openConnection();
            c.setRequestMethod(method); c.setConnectTimeout(connectTimeout); c.setReadTimeout(readTimeout);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("User-Agent", "GoldenBalloon-Android/4.7.1-PATCH20");
            if (idempotencyKey != null && !idempotencyKey.isEmpty()) c.setRequestProperty("Idempotency-Key", idempotencyKey);
            if ("POST".equals(method)) {
                c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                byte[] data = (payload == null ? new JSONObject() : payload).toString().getBytes(StandardCharsets.UTF_8);
                if (data.length > MAX_RESPONSE_BYTES) throw new IOException("La petición JSON supera el límite seguro de 64 KiB.");
                c.setFixedLengthStreamingMode(data.length);
                try (OutputStream out = c.getOutputStream()) { out.write(data); }
            }
            int code = c.getResponseCode();
            InputStream in = code >= 200 && code < 400 ? c.getInputStream() : c.getErrorStream();
            String body = readBounded(in, MAX_RESPONSE_BYTES);
            if (code < 200 || code >= 300) {
                String message = body;
                try { JSONObject err = new JSONObject(body); message = err.optString("error", err.optString("message", body)); }
                catch (Exception ignored) { }
                throw new HttpStatusException(code, "HTTP " + code + (message == null || message.trim().isEmpty() ? "" : ": " + message));
            }
            try { return new JSONObject(body); }
            catch (Exception ex) { throw new IOException("El servidor contestó HTTP " + code + ", pero la respuesta no es JSON válido: " + trim(body, 500), ex); }
        } catch (HttpStatusException ex) { throw ex; }
        catch (IOException ex) { throw new IOException(conciseError(ex), ex); }
        finally { if (c != null) c.disconnect(); }
    }

    private static String readBounded(InputStream in, int limit) throws IOException {
        if (in == null) return "";
        try (InputStream src = in; ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buf = new byte[2048]; int n;
            while ((n = src.read(buf)) != -1) {
                if (bytes.size() + n > limit) throw new IOException("La respuesta del servidor supera el límite de 64 KiB.");
                bytes.write(buf, 0, n);
            }
            return bytes.toString("UTF-8");
        }
    }

    private static final class HttpStatusException extends IOException {
        final int status;
        HttpStatusException(int status, String message) { super(message); this.status = status; }
    }

    static String conciseError(Throwable error) {
        if (error == null) return "error de red no identificado";
        Throwable root = error;
        while (root.getCause() != null && root.getCause() != root && root.getCause() instanceof IOException) root = root.getCause();
        if (root instanceof HttpStatusException && ((HttpStatusException) root).status == 405)
            return "HTTP 405: el servidor configurado no implementa POST /v1/matchmaking/quick. Despliega el backend Golden Balloon actualizado y configura su URL HTTPS; no se inventará una partida.";
        if (root instanceof UnknownHostException) return "DNS: no se pudo resolver el host de señalización. Verifica GB_SIGNALING_URL/DNS y que el despliegue exista. (" + root.getMessage() + ")";
        if (root instanceof SSLHandshakeException || root.getClass().getName().contains("CertificateException")) return "TLS: el certificado HTTPS no es confiable o está mal configurado. Renueva el certificado y usa la URL HTTPS correcta. (" + root.getMessage() + ")";
        if (root instanceof SocketTimeoutException) return "Tiempo de espera agotado; el servidor puede estar despertando en Render o no ser accesible. Reintenta. (" + root.getMessage() + ")";
        if (root instanceof ConnectException || root instanceof NoRouteToHostException) return "No se pudo abrir conexión TCP: comprueba Internet, firewall y que el servicio esté escuchando. (" + root.getMessage() + ")";
        return trim(root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage(), 1000);
    }
    private static String trim(String value, int max) { if (value == null) return ""; String s=value.replace('\0',' ').trim(); return s.length()>max?s.substring(0,max):s; }

    /** Returns observed TCP connect times for the service's allow-listed relay pool. */
    static JSONArray measureRelayLatencies(String base) {
        JSONArray results = new JSONArray(); ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            JSONObject catalog = get(base, "/v1/relays"); JSONArray relays = catalog.optJSONArray("relays"); if (relays == null) return results;
            int sharedPort = catalog.optInt("relayPort", 27312); List<Future<JSONObject>> futures = new ArrayList<>();
            for (int i = 0; i < relays.length(); i++) {
                JSONObject candidate = relays.optJSONObject(i); if (candidate == null) continue;
                final String host = candidate.optString("host", ""); final int port = candidate.optInt("port", sharedPort);
                if (host.isEmpty() || port < 1 || port > 65535) continue;
                futures.add(pool.submit(new Callable<JSONObject>() { public JSONObject call() {
                    JSONObject out = new JSONObject(); long start = System.nanoTime(); boolean ok = false; long ms = -1;
                    try (Socket socket = new Socket()) { socket.connect(new InetSocketAddress(host, port), 550); ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start); ok = true; }
                    catch (Exception ignored) { }
                    try { out.put("host", host); out.put("latencyMs", ms); out.put("reachable", ok); out.put("region", candidate.optString("region", "AUTO")); } catch (Exception ignored) { }
                    return out;
                }}));
            }
            for (Future<JSONObject> f : futures) { try { results.put(f.get(1200, TimeUnit.MILLISECONDS)); } catch (Exception ignored) { } }
        } catch (Exception ignored) { /* optional for older signaling deployments */ }
        finally { pool.shutdownNow(); }
        return results;
    }

    static String extractCode(String text) {
        String raw = text == null ? "" : text.toUpperCase(java.util.Locale.ROOT);
        Matcher labelled = Pattern.compile("(?:ROOM\\s*CODE|JOIN\\s*CODE|C[ÓO]DIGO|SALA)\\s*[:#=-]?\\s*([A-Z0-9]{4})(?![A-Z0-9])").matcher(raw);
        if (labelled.find()) return labelled.group(1);
        Matcher token = Pattern.compile("(?:^|[^A-Z0-9])([A-Z0-9]{4})(?![A-Z0-9])").matcher(raw);
        while (token.find()) if (token.group(1).matches(".*[0-9].*")) return token.group(1);
        String compact = raw.replaceAll("[^A-Z0-9]", ""); return compact.matches("[A-Z0-9]{4}") ? compact : "";
    }
    static JSONObject object(String... pairs) throws Exception {
        JSONObject o = new JSONObject(); for (int i = 0; i + 1 < pairs.length; i += 2) o.put(pairs[i], pairs[i + 1]); return o;
    }
}
