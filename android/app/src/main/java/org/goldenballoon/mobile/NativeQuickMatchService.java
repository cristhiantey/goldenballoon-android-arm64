package org.goldenballoon.mobile;

import org.json.JSONObject;
import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Native menu matchmaking worker. It presents a full 60-second countdown after the
 * local ROM/configuration preflight; a broken service cannot create an infinite spinner.
 * This class never invents a room code: only a server-confirmed response is accepted.
 */
final class NativeQuickMatchService {
    static final int IDLE = 0, SEARCHING = 1, MATCHED = 2, NOT_FOUND = 3, CANCELLED = 4, ERROR = 5;
    private static final long SEARCH_MS = 60_000L;
    private final GameActivity game;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "GB-Native-QuickMatch"); t.setDaemon(true); return t;
    });
    private Future<?> future;
    private AtomicBoolean cancelFlag = new AtomicBoolean(false);

    NativeQuickMatchService(GameActivity activity) { game = activity; }

    synchronized void start(int players, int regionIndex) {
        cancelFlag.set(true);
        if (future != null) future.cancel(true);
        cancelFlag = new AtomicBoolean(false);
        final AtomicBoolean cancelled = cancelFlag;
        final int maxPlayers = Math.max(2, Math.min(4, players));
        final String region = regionCode(regionIndex);
        publish(SEARCHING, 60, 1, maxPlayers, "BUSCANDO JUGADOR");
        future = executor.submit(() -> runSearch(cancelled, maxPlayers, region));
    }

    synchronized void cancel() {
        cancelFlag.set(true);
        if (future != null) future.cancel(true);
        publish(CANCELLED, 0, 0, 0, "Búsqueda cancelada.");
    }

    void shutdown() {
        cancel();
        executor.shutdownNow();
    }

    private void runSearch(AtomicBoolean cancelled, int maxPlayers, String region) {
        String base = InternetRoomApi.resolveBase(game.prefsForNativeQuickMatch().data.optString("p2pServerUrl", ""));
        String fingerprint = "", token = "", code = "", failure = "";
        // Keep the creation key until a room/token is received. If the first
        // HTTP response is lost, retrying must return the same room, not make
        // a second abandoned queue entry.
        String creationIdempotencyKey = java.util.UUID.randomUUID().toString();
        JSONObject result = null;
        boolean networkBlocked = false;
        long nextRequestAt = 0;
        String playerName = cleanPlayerName(game.prefsForNativeQuickMatch().data.optString("p2pPlayerName",
            game.prefsForNativeQuickMatch().data.optString("onlineName", "Jugador")));
        // Parche V4.9: cada jugador tiene una identificación propia y estable.
        // Se genera una sola vez y queda guardada; el servidor la devuelve en
        // la lista de la sala para distinguir anfitrión e invitados.
        String playerId = game.prefsForNativeQuickMatch().data.optString("p2pPlayerId", "");
        if (!playerId.matches("[A-Za-z0-9-]{8,64}")) {
            playerId = java.util.UUID.randomUUID().toString();
            game.prefsForNativeQuickMatch().put("p2pPlayerId", playerId);
            game.savePrefs();
        }

        try { fingerprint = game.multiplayerRomFingerprint(); }
        catch (Throwable ex) { failure = "No se pudo verificar la ROM activa."; }
        if (fingerprint.isEmpty() && failure.isEmpty()) failure = "No se pudo verificar la ROM activa. Reinicia con una ROM compatible.";
        if (base.isEmpty() && failure.isEmpty()) failure = "No hay URL HTTPS de señalización configurada.";
        // V4.8: wake the signaling service BEFORE the search countdown starts.
        // A free-tier service can take ~60 s to cold-start; in V4.7.1 that wake-up
        // ate the whole 60 s search window, so quick match almost always failed
        // even when the server existed. The wake phase has its own budget and
        // its own native-menu message, and the search timer starts afterwards.
        boolean healthChecked = false;
        org.json.JSONArray relayLatencies = new org.json.JSONArray();
        if (failure.isEmpty()) {
            publishFor(cancelled, SEARCHING, 60, 1, maxPlayers, "CONECTANDO CON EL SERVIDOR…");
            try {
                InternetRoomApi.awaitHealthy(base, message ->
                    publishFor(cancelled, SEARCHING, 60, 1, maxPlayers, "CONECTANDO CON EL SERVIDOR…"));
                healthChecked = true;
                try { relayLatencies = InternetRoomApi.measureRelayLatencies(base); }
                catch (Throwable ignored) { /* relay choice falls back to region scoring */ }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            } catch (Exception ex) {
                // Parche V4.9: que el servidor no responda al despertar ya NO
                // cancela la búsqueda. Se anota el motivo y el bucle sigue
                // reintentando durante toda la cuenta atrás de 60 s.
                failure = InternetRoomApi.conciseError(ex);
            }
        }
        // Give the user a full minute of visible lobby time after local preflight,
        // even when hashing a large ROM takes a few seconds.
        final long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(SEARCH_MS);
        // Parche V4.9: se elimina la salida instantánea por preflight. Antes,
        // con el servidor caído/404, la búsqueda terminaba en ~1 s y el
        // jugador veía una cancelación inmediata en vez de una búsqueda.

        while (!cancelled.get() && !Thread.currentThread().isInterrupted() && System.nanoTime() < deadline) {
            long remainingMs = Math.max(0L, TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime()));
            int seconds = (int)Math.min(60, (remainingMs + 999L) / 1000L);
            int playersNow = result == null ? 1 : Math.max(1, result.optInt("players", 1));
            publishFor(cancelled, SEARCHING, seconds, playersNow, maxPlayers, failure.isEmpty() ? "BUSCANDO JUGADOR" : failure);

            if (!networkBlocked && System.nanoTime() >= nextRequestAt) {
                try {
                    if (!healthChecked) {
                        JSONObject health = InternetRoomApi.getBounded(base, "/health", 1500, 1800);
                        String service = health.optString("service", "");
                        if (!"goldenballoon-p2p-signaling".equals(service)) {
                            throw new IOException("Servidor incompatible: /health no identifica goldenballoon-p2p-signaling.");
                        }
                        healthChecked = true;
                    }
                    JSONObject payload = InternetRoomApi.object(
                        "build", "4.9", "mode", "race", "region", region,
                        "maxPlayers", String.valueOf(maxPlayers), "romFingerprint", fingerprint,
                        "playerName", playerName, "playerId", playerId);
                    if (relayLatencies.length() > 0) payload.put("relayLatencies", relayLatencies);
                    if (result != null && !token.isEmpty()) payload.put("token", token);
                    result = InternetRoomApi.postBounded(base, "/v1/matchmaking/quick", payload, 1800, 2300,
                        token.isEmpty() ? creationIdempotencyKey : java.util.UUID.randomUUID().toString());
                    String responseCode = InternetRoomApi.extractCode(result.optString("code", ""));
                    String responseToken = result.optString("token", "");
                    if (!responseCode.isEmpty()) code = responseCode;
                    if (!responseToken.isEmpty() && token.isEmpty()) {
                        token = responseToken;
                        creationIdempotencyKey = java.util.UUID.randomUUID().toString();
                    } else if (!responseToken.isEmpty()) token = responseToken;
                    failure = "";
                    String status = result.optString("status", "");
                    boolean full = result.optInt("players", 1) >= result.optInt("maxPlayers", maxPlayers);
                    if ("matched".equals(status) || full) {
                        String relay = result.optString("relayHost", "");
                        int port = result.optInt("relayPort", 27312);
                        String confirmedRom = result.optString("romFingerprint", "").toLowerCase(Locale.ROOT);
                        if (code.length() != 4 || token.isEmpty() || !relay.matches("[A-Za-z0-9.-]{1,127}") || port < 1 || port > 65535) {
                            throw new IOException("Respuesta de matchmaking incompleta; no se conectó una sala sin validar.");
                        }
                        if (!fingerprint.toLowerCase(Locale.ROOT).equals(confirmedRom)) {
                            throw new IOException("El servidor no confirmó la misma ROM. No se iniciará la partida.");
                        }
                        org.json.JSONArray roomPlayers = result.optJSONArray("roomPlayers");
                        if (roomPlayers != null && roomPlayers.length() > 0) {
                            boolean selfListed = false;
                            for (int i = 0; i < roomPlayers.length(); i++) {
                                if (playerId.equals(roomPlayers.optJSONObject(i) == null ? "" : roomPlayers.optJSONObject(i).optString("id", ""))) { selfListed = true; break; }
                            }
                            if (!selfListed) throw new IOException("La sala confirmada no incluye tu identificación de jugador.");
                        }
                        final boolean[] configured = {false};
                        final boolean[] allowConfiguration = {true};
                        final Object lock = new Object();
                        final CountDownLatch configuredLatch = new CountDownLatch(1);
                        final String matchedCode = code;
                        final String matchedToken = token;
                        final JSONObject matchedResult = result;
                        game.runOnUiThread(() -> {
                            synchronized (lock) {
                                try {
                                    if (!cancelled.get() && allowConfiguration[0]) {
                                        configured[0] = game.configureInternetRoom(matchedCode, matchedToken,
                                            matchedResult.optString("role", "guest"), relay, port,
                                            matchedResult.optInt("maxPlayers", maxPlayers), false);
                                    }
                                } finally { configuredLatch.countDown(); }
                            }
                        });
                        long waitMs = Math.max(1L, Math.min(2500L, TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())));
                        boolean callbackCompleted = configuredLatch.await(waitMs, TimeUnit.MILLISECONDS);
                        synchronized (lock) {
                            if (!callbackCompleted || !configured[0]) allowConfiguration[0] = false;
                        }
                        if (!callbackCompleted || !configured[0]) throw new IOException("La partida fue encontrada, pero el motor nativo no pudo preparar la conexión a tiempo.");
                        publishFor(cancelled, MATCHED, 0, matchedResult.optInt("players", maxPlayers), matchedResult.optInt("maxPlayers", maxPlayers), "PARTIDA ENCONTRADA");
                        return;
                    }
                    nextRequestAt = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(950);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt(); break;
                } catch (Exception ex) {
                    failure = InternetRoomApi.conciseError(ex);
                    int statusCode = statusCode(failure);
                    // HTTP 405 means the public URL is not this application's current backend;
                    // don't hammer it. Keep the native one-minute countdown and report honestly.
                    if (statusCode == 405 || statusCode == 400 || statusCode == 401 || statusCode == 403 ||
                        failure.contains("Servidor incompatible")) networkBlocked = true;
                    nextRequestAt = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(networkBlocked ? 60_000L : 1800L);
                }
            }
            try { Thread.sleep(200L); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); break; }
        }

        if (!code.isEmpty() && !token.isEmpty() && !base.isEmpty()) {
            try { InternetRoomApi.postBounded(base, "/v1/rooms/" + code + "/leave",
                InternetRoomApi.object("token", token), 1000, 1200); }
            catch (Exception ignored) { /* best effort cleanup; server TTL is the final fallback */ }
        }
        if (cancelled.get() || Thread.currentThread().isInterrupted()) {
            publishFor(cancelled, CANCELLED, 0, 0, maxPlayers, "Búsqueda cancelada.");
        } else {
            publishFor(cancelled, NOT_FOUND, 0, 1, maxPlayers, failure.isEmpty()
                ? "Sin rivales en este momento. Reintenta o crea una sala con código desde el menú Multijugador y compártelo con un amigo."
                : failure);
        }
    }

    /** Ignore stale workers after cancel/retry so an old result cannot overwrite a new search. */
    private void publishFor(AtomicBoolean owner, int state, int seconds, int players, int maxPlayers, String message) {
        synchronized (this) {
            if (owner != cancelFlag) return;
            publish(state, seconds, players, maxPlayers, message);
        }
    }

    private void publish(int state, int seconds, int players, int maxPlayers, String message) {
        game.publishNativeQuickMatchUpdate(state, Math.max(0, Math.min(60, seconds)),
            Math.max(0, players), Math.max(0, maxPlayers), message == null ? "" : message);
    }

    private static int statusCode(String message) {
        if (message == null) return 0;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("HTTP\\s+(\\d{3})").matcher(message);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    private static String cleanPlayerName(String value) {
        String clean = value == null ? "Jugador" : value.replaceAll("[\\p{Cntrl}]", " ").trim().replaceAll("\\s+", " ");
        if (clean.isEmpty()) clean = "Jugador";
        return clean.length() > 24 ? clean.substring(0, 24) : clean;
    }

    private static String regionCode(int index) {
        String[] values = {"AUTO", "BR", "SA", "US", "EU", "ASIA", "CN", "IN", "JP", "KR", "MENA", "AF", "OC"};
        return values[Math.max(0, Math.min(values.length - 1, index))];
    }
}
