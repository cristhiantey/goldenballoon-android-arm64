package org.goldenballoon.mobile;

import android.content.Context;
import android.os.StatFs;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

/** Public DKR-R community catalogue adapter. No account or private token is needed for browsing. */
final class ModStoreClient {
    static final String API = "https://dkr-mod-library-api.ross-macgregorbars.workers.dev";
    static final String SITE = "https://positron-portal.com/dkr-r/index.html";
    private static final String DOWNLOAD_PREFIX = "https://positron-portal.com/dkr-r/downloads/";
    private static final long MAX_PACKAGE_BYTES = 2L * 1024L * 1024L * 1024L;
    private static final int MAX_PAGE_BYTES = 4 * 1024 * 1024;
    private static final long MIN_FREE_BYTES = 16L * 1024L * 1024L;
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z0-9_-]{1,160}");
    private static final int MAX_COVER_BYTES = 1536 * 1024;
    // Keep the native renderer/ROM memory budget in mind: covers are thumbnails,
    // so cache at most 4 MiB (or 1/32 of the Java heap) and never retain full-size art.
    private static int coverCacheBudgetBytes() {
        long heap = Runtime.getRuntime().maxMemory();
        return (int)Math.max(512L * 1024L, Math.min(4L * 1024L * 1024L, heap / 32L));
    }
    private static final AtomicLong COVER_CACHE_EPOCH = new AtomicLong(0L);
    private static final LruCache<String, Bitmap> COVER_CACHE = new LruCache<String, Bitmap>(coverCacheBudgetBytes()) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return value == null ? 0 : Math.max(1, value.getByteCount());
        }
    };

    interface ProgressListener { void onProgress(String stage, long current, long total); }

    static final class Item {
        final JSONObject raw;
        final JSONObject release;
        final String id, title, author, summary, category, requirements, version, extension;
        final int downloads;
        final String coverImageUrl;
        final List<String> galleryImageUrls;
        Item(JSONObject row) {
            raw = row;
            id = clean(row.optString("id", ""), 160);
            title = clean(row.optString("title", "Mod sin título"), 200);
            author = clean(row.optString("author", "Comunidad"), 100);
            summary = clean(row.optString("summary", "Sin descripción publicada."), 1600);
            category = clean(row.optString("category", ""), 32).toLowerCase(Locale.ROOT);
            downloads = Math.max(0, row.optInt("downloadCount", 0));
            release = chooseRelease(row);
            requirements = buildRequirements(row, release);
            version = clean(release == null ? row.optString("version", "") : release.optString("version", row.optString("version", "")), 80);
            String name = release == null ? row.optString("fileName", "") : release.optString("fileName", "");
            if (name.isEmpty() && release != null) name = urlFileName(release.optString("fileUrl", ""));
            int dot = name.lastIndexOf('.');
            extension = dot >= 0 ? name.substring(dot).toLowerCase(Locale.ROOT) : "";
            List<String> images = extractImageUrls(row);
            coverImageUrl = images.isEmpty() ? "" : images.get(0);
            galleryImageUrls = Collections.unmodifiableList(images);
        }
        boolean canInstall() {
            return release != null && (extension.equals(".zip") || extension.equals(".dkrmap") || extension.equals(".xdelta"));
        }
        String compatibilityLabel() {
            if (release == null) return "INCOMPATIBLE · sin versión descargable";
            if (!canInstall()) return "INCOMPATIBLE · formato no importable en esta versión";
            if (category.equals("tracks") || extension.equals(".dkrmap"))
                return "INCOMPATIBLE CON LA CARRERA · runtime de pistas aún no integrado";
            if (category.equals("legacy"))
                return "COMPATIBLE CONDICIONAL · exige que la ROM coincida con la revisión base declarada";
            return "PENDIENTE DE VALIDACIÓN · importador disponible";
        }
        int compatibilityLevel() {
            if (release == null || !canInstall() || category.equals("tracks") || extension.equals(".dkrmap")) return 0;
            if (category.equals("legacy")) return 1;
            return 2;
        }
        String unsupportedReason() {
            if (release == null) return "El elemento no tiene una versión publicada.";
            if (category.equals("legacy") && extension.equals(".zip")) return "El ZIP se comprobará al descargarlo: solo se instalará en Legacy si contiene exactamente un parche .xdelta compatible.";
            if (extension.equals(".bps") || extension.equals(".ips")) return "Formato de parche detectado, pero el motor Android todavía no incluye un aplicador BPS/IPS.";
            if (extension.equals(".rtz") || extension.equals(".nrm") || extension.equals(".dkrcode") || extension.equals(".7z")) return "El formato se conserva en la tienda, pero GoldenBalloon V4.7 no tiene un importador compatible para aplicarlo.";
            if (!canInstall()) return "No se ha publicado un archivo en un formato que pueda instalar este motor.";
            if (category.equals("legacy") && !(extension.equals(".xdelta") || extension.equals(".zip"))) return "Legacy requiere un parche XDelta compatible con la ROM indicada.";
            return "";
        }
    }

    static final class Downloaded {
        final File file;
        final String sha256, fileName, releaseId;
        Downloaded(File f, String sha, String name, String rid) { file=f; sha256=sha; fileName=name; releaseId=rid; }
    }

    private ModStoreClient() {}

    private static String buildRequirements(JSONObject row, JSONObject release) {
        List<String> parts = new ArrayList<>();
        String primary = release == null
            ? row.optString("requirements", row.optString("testedVersion", ""))
            : release.optString("requirements", row.optString("requirements", row.optString("testedVersion", "")));
        primary = clean(primary, 1200);
        if (!primary.isEmpty() && !"null".equalsIgnoreCase(primary)) parts.add(primary);
        String[][] fields = {
            {"Versión probada", "testedVersion"}, {"Versión mínima", "minGameVersion"},
            {"Versión máxima", "maxGameVersion"}, {"ROM requerida", "requiredRom"},
            {"Build ROM base", "baseRomBuild"}, {"Región ROM", "requiredRomRegion"},
            {"SHA-256 ROM", "baseRomSha256"}, {"SHA-1 ROM", "baseRomSha1"},
            {"Depende de", "requires"}, {"Conflictos", "conflicts"},
            {"Plataformas probadas", "testedPlatforms"}, {"Plataforma requerida", "platform"},
            {"Método de instalación", "installMethod"}, {"Orden de carga", "loadOrder"},
            {"Memoria requerida", "requiredMemory"}, {"Versión del formato", "formatVersion"},
            {"Recursos requeridos", "requiredResources"}, {"Incompatible con", "incompatibleWith"}
        };
        for (String[] field : fields) {
            Object value = release != null && release.has(field[1]) ? release.opt(field[1]) : row.opt(field[1]);
            if (value == null || value == JSONObject.NULL) continue;
            String text = value instanceof JSONArray || value instanceof JSONObject ? value.toString() : String.valueOf(value);
            text = clean(text, 400);
            if (text.isEmpty() || "null".equalsIgnoreCase(text)) continue;
            String part = field[0] + ": " + text;
            if (!parts.contains(part) && !primary.equals(text)) parts.add(part);
        }
        StringBuilder combined = new StringBuilder();
        for (String part : parts) {
            if (combined.length() > 0) combined.append('\n');
            combined.append(part);
        }
        return clean(combined.toString(), 2000);
    }

    private static List<String> extractImageUrls(JSONObject row) {
        LinkedHashSet<String> urls = new LinkedHashSet<>();
        String[] direct = {"coverImageUrl", "coverUrl", "cover", "thumbnailUrl", "thumbnail", "imageUrl", "image", "bannerUrl", "banner", "artwork", "previewImage", "preview", "picture", "headerImage", "iconUrl"};
        for (String key : direct) addImageValues(row.opt(key), urls, 0);
        String[] collections = {"images", "screenshots", "gallery", "media", "photos"};
        for (String key : collections) addImageValues(row.opt(key), urls, 0);
        List<String> result = new ArrayList<>();
        for (String url : urls) { result.add(url); if (result.size() >= 5) break; }
        return result;
    }

    private static void addImageValues(Object value, LinkedHashSet<String> urls, int depth) {
        if (value == null || value == JSONObject.NULL || depth > 2 || urls.size() >= 8) return;
        if (value instanceof String) {
            String candidate = clean((String) value, 2048);
            if (isSafeImageUrl(candidate)) urls.add(candidate);
            return;
        }
        if (value instanceof JSONArray) {
            JSONArray array = (JSONArray) value;
            for (int i = 0; i < Math.min(array.length(), 8) && urls.size() < 8; i++) addImageValues(array.opt(i), urls, depth + 1);
            return;
        }
        if (value instanceof JSONObject) {
            JSONObject object = (JSONObject) value;
            for (String key : new String[]{"url", "src", "imageUrl", "thumbnailUrl", "original", "large", "small"}) {
                if (object.has(key)) addImageValues(object.opt(key), urls, depth + 1);
            }
        }
    }

    private static boolean isSafeImageUrl(String text) {
        if (text == null || text.isEmpty() || text.length() > 2048 || text.indexOf('\\') >= 0) return false;
        try {
            URI uri = URI.create(text);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && !uri.getHost().isEmpty() &&
                    uri.getUserInfo() == null && (uri.getPort() == -1 || uri.getPort() == 443) && uri.getRawFragment() == null;
        } catch (RuntimeException ex) { return false; }
    }

    static Bitmap cachedCoverImage(String url) {
        if (url == null || url.isEmpty()) return null;
        synchronized (COVER_CACHE) { return COVER_CACHE.get(url); }
    }

    static void trimCoverCache() {
        COVER_CACHE_EPOCH.incrementAndGet();
        synchronized (COVER_CACHE) { COVER_CACHE.trimToSize(0); }
    }

    static Bitmap fetchCoverImage(Context context, String text, int requestedWidth, int requestedHeight) {
        if (!isSafeImageUrl(text) || Thread.currentThread().isInterrupted()) return null;
        final long cacheEpoch = COVER_CACHE_EPOCH.get();
        Bitmap cached = cachedCoverImage(text);
        if (cached != null) return cached;
        HttpURLConnection connection = null;
        Bitmap bitmap = null;
        byte[] bytes = null;
        try {
            connection = openHttps(text);
            connection.setConnectTimeout(7000);
            connection.setReadTimeout(9000);
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) return null;
            String type = connection.getContentType();
            if (type == null || !type.toLowerCase(Locale.ROOT).startsWith("image/")) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192]; int n;
            try (InputStream in = new BufferedInputStream(connection.getInputStream())) {
                while ((n = in.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted()) return null;
                    if (out.size() + n > MAX_COVER_BYTES) return null;
                    out.write(buffer, 0, n);
                }
            }
            bytes = out.toByteArray(); out.reset();
            BitmapFactory.Options bounds = new BitmapFactory.Options(); bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
            if (Thread.currentThread().isInterrupted() || bounds.outWidth < 1 || bounds.outHeight < 1 || bounds.outWidth > 12000 || bounds.outHeight > 12000) return null;
            int targetW = Math.max(1, Math.min(320, requestedWidth > 0 ? requestedWidth : 320));
            int targetH = Math.max(1, Math.min(180, requestedHeight > 0 ? requestedHeight : 180));
            int sample = 1;
            while ((bounds.outWidth / sample) > targetW || (bounds.outHeight / sample) > targetH) {
                if (sample > (1 << 28)) return null;
                sample <<= 1;
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = Bitmap.Config.RGB_565;
            options.inDither = true;
            options.inScaled = false;
            bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
            if (bitmap != null && !Thread.currentThread().isInterrupted()) {
                synchronized (COVER_CACHE) {
                    if (cacheEpoch != COVER_CACHE_EPOCH.get() || Thread.currentThread().isInterrupted()) {
                        if (!bitmap.isRecycled()) bitmap.recycle();
                        return null;
                    }
                    COVER_CACHE.put(text, bitmap);
                }
                return bitmap;
            }
            if (bitmap != null) { bitmap.recycle(); bitmap = null; }
            return null;
        } catch (Throwable error) {
            if (bitmap != null && !bitmap.isRecycled()) try { bitmap.recycle(); } catch (Throwable ignored) {}
            if (context != null) CrashDiagnostics.recordFailure(context, "Carga de portada de tienda", error);
            else android.util.Log.w("GoldenBalloon", "Cover decode failed", error);
            return null;
        } finally {
            if (bytes != null) java.util.Arrays.fill(bytes, (byte)0);
            if (connection != null) connection.disconnect();
        }
    }

    static List<Item> fetchCatalogue() throws IOException {
        List<Item> result = new ArrayList<>();
        Set<String> ids = new HashSet<>(), cursors = new HashSet<>();
        String cursor = "";
        long totalBytes = 0;
        for (int pageNo=0; pageNo<100; pageNo++) {
            String path = API + "/v1/catalogue" + (cursor.isEmpty() ? "" : "?cursor=" + URLEncoder.encode(cursor, "UTF-8"));
            JSONObject page = getJson(path, MAX_PAGE_BYTES);
            JSONArray rows = page.optJSONArray("items");
            if (rows == null || rows.length() > 1000) throw new IOException("La tienda devolvió una página de catálogo inválida.");
            for (int i=0; i<rows.length(); i++) {
                JSONObject row = rows.optJSONObject(i);
                if (row == null) continue;
                String id = clean(row.optString("id", ""), 160);
                if (!IDENTIFIER.matcher(id).matches()) continue;
                if (!ids.add(id)) continue;
                totalBytes += row.toString().length();
                if (totalBytes > 24L * 1024L * 1024L || ids.size() > 10000) throw new IOException("El catálogo supera el límite de memoria seguro para Android.");
                result.add(new Item(row));
            }
            cursor = page.optString("nextCursor", "");
            if (cursor.isEmpty() || cursor.equals("null")) return Collections.unmodifiableList(result);
            if (!cursors.add(cursor)) throw new IOException("La tienda devolvió un cursor repetido.");
        }
        throw new IOException("El catálogo supera el límite de paginación (100 páginas).");
    }

    static Downloaded download(Context context, Item item, ProgressListener progress) throws IOException {
        if (item == null || item.release == null) throw new IOException("El elemento no tiene una versión descargable.");
        String releaseId = clean(item.release.optString("id", ""), 160);
        if (!IDENTIFIER.matcher(releaseId).matches()) throw new IOException("ID de versión no válido.");
        JSONObject proof = getJson(API + "/v1/launcher/releases/" + releaseId, 64 * 1024);
        String sha = proof.optString("sha256", "").toLowerCase(Locale.ROOT);
        long bytes = proof.optLong("bytes", -1);
        String urlText = proof.optString("url", "");
        String fileName = clean(proof.optString("fileName", ""), 180);
        if (!sha.matches("[0-9a-f]{64}") || bytes < 1 || bytes > MAX_PACKAGE_BYTES) throw new IOException("La tienda no publicó una prueba de integridad válida para esta versión.");
        if (!trustedDownloadUrl(urlText)) throw new IOException("La dirección de descarga no pertenece al dominio oficial de paquetes DKR-R.");
        if (fileName.isEmpty()) fileName = urlFileName(urlText);
        fileName = safeFileName(fileName);
        int dot = fileName.lastIndexOf('.');
        String ext = dot >= 0 ? fileName.substring(dot).toLowerCase(Locale.ROOT) : "";
        if (!allowedExtension(ext)) throw new IOException("Formato publicado no admitido por este gestor: " + ext);

        File root = new File(context.getFilesDir(), "modstore/downloads");
        if (!root.isDirectory() && !root.mkdirs() && !root.isDirectory()) throw new IOException("No se pudo crear el almacenamiento privado de la tienda.");
        StatFs stat = new StatFs(root.getAbsolutePath());
        if (stat.getAvailableBytes() < bytes + MIN_FREE_BYTES) throw new IOException("No hay espacio libre suficiente para descargar y verificar el paquete.");
        String slug = safeFileName(item.id + "_" + releaseId + "_" + fileName);
        File target = new File(root, slug);
        File part = new File(root, slug + ".part");
        if (!target.getCanonicalFile().getParentFile().equals(root.getCanonicalFile())) throw new IOException("Destino de descarga no seguro.");
        if (part.exists() && !part.delete()) throw new IOException("No se pudo limpiar una descarga incompleta anterior.");

        HttpURLConnection connection = openHttps(urlText);
        try {
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) throw new IOException("La tienda respondió HTTP " + status + " al descargar.");
            String type = connection.getContentType();
            if (type != null && type.toLowerCase(Locale.ROOT).contains("text/html")) throw new IOException("El servidor devolvió una página HTML, no un paquete.");
            MessageDigest digest = sha256Digest();
            byte[] buffer = new byte[128 * 1024]; long received=0;
            long nextReport=0;
            try (InputStream in = new BufferedInputStream(connection.getInputStream());
                 FileOutputStream raw = new FileOutputStream(part);
                 BufferedOutputStream out = new BufferedOutputStream(raw)) {
                int n;
                while ((n=in.read(buffer))!=-1) {
                    received += n;
                    if (received > bytes || received > MAX_PACKAGE_BYTES) throw new IOException("La descarga supera el tamaño firmado por el manifiesto.");
                    digest.update(buffer,0,n); out.write(buffer,0,n);
                    if (progress!=null && (received>=nextReport || received==bytes)) { progress.onProgress("Descargando y verificando " + item.title, received, bytes); nextReport=received+1024*1024; }
                }
                out.flush(); raw.getFD().sync();
            }
            String actual = toHex(digest.digest());
            if (received != bytes) throw new IOException("La descarga está incompleta: " + received + " de " + bytes + " bytes.");
            if (!actual.equals(sha)) throw new IOException("SHA-256 no coincide con el manifiesto de la tienda; paquete rechazado.");
            if (!hasExpectedMagic(part, ext)) throw new IOException("La firma binaria no coincide con la extensión publicada.");
            if (target.exists() && !target.delete()) throw new IOException("No se pudo sustituir el paquete en caché.");
            if (!part.renameTo(target)) throw new IOException("No se pudo finalizar de forma atómica la descarga verificada.");
            if (progress!=null) progress.onProgress("Paquete verificado por SHA-256",bytes,bytes);
            return new Downloaded(target, actual, fileName, releaseId);
        } catch (IOException ex) {
            if (part.exists()) part.delete();
            throw ex;
        } finally { connection.disconnect(); }
    }

    static boolean trustedDownloadUrl(String text) {
        if (text == null || text.length() > 2048 || text.indexOf('\\') >= 0 || text.indexOf('?') >= 0 || text.indexOf('#') >= 0) return false;
        try {
            URI uri = URI.create(text);
            return "https".equalsIgnoreCase(uri.getScheme()) && "positron-portal.com".equalsIgnoreCase(uri.getHost()) &&
                    uri.getUserInfo()==null && uri.getPort()==-1 && uri.getRawQuery()==null && uri.getRawFragment()==null &&
                    uri.getPath()!=null && uri.getPath().startsWith("/dkr-r/downloads/") && text.startsWith(DOWNLOAD_PREFIX);
        } catch (RuntimeException ex) { return false; }
    }

    static JSONObject chooseRelease(JSONObject row) {
        JSONArray releases = row.optJSONArray("releases");
        if (releases == null || releases.length()==0) return null;
        String current = row.optString("currentReleaseId", "");
        if (!current.isEmpty() && !current.equals("null")) {
            for (int i=0;i<releases.length();i++) {
                JSONObject r=releases.optJSONObject(i);
                if (r!=null && current.equals(r.optString("id", ""))) return r;
            }
        }
        return releases.optJSONObject(0);
    }

    private static JSONObject getJson(String text, int limit) throws IOException {
        HttpURLConnection c = openHttps(text);
        try {
            int code=c.getResponseCode();
            if(code!=HttpURLConnection.HTTP_OK) throw new IOException("La tienda respondió HTTP " + code + ".");
            String type=c.getContentType();
            if(type!=null && type.toLowerCase(Locale.ROOT).contains("text/html")) throw new IOException("La API devolvió HTML en vez de JSON.");
            ByteArrayOutputStream out=new ByteArrayOutputStream(); byte[] buffer=new byte[8192]; int total=0,n;
            try(InputStream in=new BufferedInputStream(c.getInputStream())) {
                while((n=in.read(buffer))!=-1) { total+=n; if(total>limit) throw new IOException("La respuesta de la tienda excede el límite seguro de tamaño."); out.write(buffer,0,n); }
            }
            try { return new JSONObject(new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8)); }
            catch(Exception ex) { throw new IOException("La API de la tienda devolvió JSON inválido.",ex); }
        } finally { c.disconnect(); }
    }

    private static HttpURLConnection openHttps(String text) throws IOException {
        URL u = new URL(text);
        if (!"https".equalsIgnoreCase(u.getProtocol())) throw new IOException("La tienda requiere HTTPS.");
        HttpURLConnection c=(HttpURLConnection)u.openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(30000); c.setInstanceFollowRedirects(false);
        c.setRequestProperty("Accept","application/json, application/octet-stream, */*");
        c.setRequestProperty("User-Agent","GoldenBalloon-Android/4.7-PATCH15");
        return c;
    }

    private static boolean hasExpectedMagic(File f,String ext) throws IOException {
        byte[] h=new byte[8]; int n;
        try(InputStream in=new FileInputStream(f)){n=in.read(h);}
        if(ext.equals(".xdelta")) return n>=4 && (h[0]&255)==0xd6 && (h[1]&255)==0xc3 && (h[2]&255)==0xc4 && h[3]==0;
        if(ext.equals(".bps")) return n>=4 && h[0]=='B' && h[1]=='P' && h[2]=='S' && h[3]=='1';
        if(ext.equals(".ips")) return n>=5 && h[0]=='P' && h[1]=='A' && h[2]=='T' && h[3]=='C' && h[4]=='H';
        if(ext.equals(".7z")) return n>=6 && h[0]=='7' && h[1]=='z' && (h[2]&255)==0xbc && (h[3]&255)==0xaf && h[4]==0x27 && h[5]==0x1c;
        return n>=2 && h[0]=='P' && h[1]=='K';
    }
    private static boolean allowedExtension(String ext) {
        return ext.equals(".zip")||ext.equals(".rtz")||ext.equals(".dkrmap")||ext.equals(".nrm")||ext.equals(".dkrcode")||ext.equals(".xdelta")||ext.equals(".bps")||ext.equals(".ips")||ext.equals(".7z");
    }
    private static String urlFileName(String text) {
        try { String path=new URL(text).getPath(); int slash=path.lastIndexOf('/'); return slash>=0?path.substring(slash+1):path; }
        catch(Exception ex){return "";}
    }
    private static String safeFileName(String value) {
        String name=clean(value,180).replaceAll("[^A-Za-z0-9._-]","_");
        while(name.startsWith(".")) name=name.substring(1);
        if(name.isEmpty()) name="mod-package.zip";
        return name;
    }
    private static String clean(String value,int max) { if(value==null)return ""; String s=value.replace('\0',' ').trim(); return s.length()>max?s.substring(0,max):s; }
    private static MessageDigest sha256Digest() throws IOException { try{return MessageDigest.getInstance("SHA-256");}catch(Exception e){throw new IOException("SHA-256 no está disponible.",e);} }
    private static String toHex(byte[] digest) { StringBuilder b=new StringBuilder(digest.length*2); for(byte v:digest)b.append(String.format(Locale.ROOT,"%02x",v&255)); return b.toString(); }
}
