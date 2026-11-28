package org.goldenballoon.mobile;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Validates and installs DKR-R .dkrmap track packages as inert user content.
 *
 * The importer intentionally does not execute mod code or patch a ROM.  It
 * validates the DKR-R manifest and stages the track's authored files beneath
 * files/custom-tracks/<id>.dkrmap.  If the track declares an associated HD pack,
 * the companion is validated against its track id and textureDigest and copied
 * to mods/<id>-hd.zip so the existing Rice texture index can discover it.
 *
 * GoldenBalloon V4.7 does not yet mount .dkrmap payloads in the native Track
 * Select/runtime path; the catalogue describes that limitation explicitly.
 */
final class DkrTrackPackManager {
    private static final int MAX_TRACK_MANIFEST_BYTES = 1024 * 1024;
    private static final int MAX_TRACK_ENTRIES = 100000;
    private static final long MAX_ENTRY_BYTES = 192L * 1024L * 1024L;
    private static final Set<String> ALLOWED_SECTIONS = new HashSet<>();

    static {
        Collections.addAll(ALLOWED_SECTIONS, "LEVEL_HEADERS", "LEVEL_MODELS",
            "LEVEL_OBJECT_MAPS", "LEVEL_NAMES", "TEXTURES_3D", "TEXTURES_2D", "SPRITES");
    }

    private DkrTrackPackManager() {}

    static final class TrackInfo {
        final String id;
        final String name;
        final String author;
        final int schemaVersion;
        final int customTextureCount;
        final boolean hasMusic;
        final boolean declaresHdPack;
        final boolean hdPackInstalled;
        final File directory;

        TrackInfo(String id, String name, String author, int schemaVersion,
                  int customTextureCount, boolean hasMusic, boolean declaresHdPack,
                  boolean hdPackInstalled, File directory) {
            this.id = id;
            this.name = name;
            this.author = author;
            this.schemaVersion = schemaVersion;
            this.customTextureCount = customTextureCount;
            this.hasMusic = hasMusic;
            this.declaresHdPack = declaresHdPack;
            this.hdPackInstalled = hdPackInstalled;
            this.directory = directory;
        }
    }

    private static final class TrackEntry {
        final String section;
        final String file;
        TrackEntry(String section, String file) { this.section = section; this.file = file; }
    }

    private static final class TrackManifest {
        String id;
        String name;
        String author;
        int schemaVersion;
        final List<TrackEntry> adds = new ArrayList<>();
        String musicFile;
        long musicBytes = -1;
        String musicSha256;
        String hdFile;
        String hdTextureDigest;
        int customTextureCount;
    }

    static File directory(Context context) {
        return new File(context.getFilesDir(), "custom-tracks");
    }

    /** Returns true when the ZIP contains one unambiguous *.dkrmap/manifest.json. */
    static boolean looksLikeTrackArchive(File archive) throws IOException {
        if (archive == null || !archive.isFile()) return false;
        try (ZipFile zip = new ZipFile(archive)) {
            int matches = 0;
            int entries = 0;
            Set<String> names = new HashSet<>();
            Enumeration<? extends ZipEntry> iterator = zip.entries();
            while (iterator.hasMoreElements()) {
                ZipEntry entry = iterator.nextElement();
                if (++entries > MAX_TRACK_ENTRIES) throw new IOException("El ZIP contiene demasiadas entradas.");
                String safe = safeZipName(entry.getName(), entry.isDirectory());
                String key = (entry.isDirectory() && safe.endsWith("/") ? safe.substring(0, safe.length()-1) : safe).toLowerCase(Locale.ROOT);
                if (!names.add(key)) throw new IOException("El ZIP contiene rutas duplicadas o ambiguas: " + safe);
                if (!entry.isDirectory() && safe.toLowerCase(Locale.ROOT).endsWith(".dkrmap/manifest.json")) matches++;
            }
            if (matches > 1) throw new IOException("El ZIP contiene más de una pista .dkrmap; importa una pista por archivo.");
            return matches == 1;
        } catch (IOException ex) {
            if (ex.getMessage() != null && (ex.getMessage().startsWith("Ruta insegura") ||
                    ex.getMessage().startsWith("El ZIP contiene") || ex.getMessage().startsWith("El ZIP contiene más de una pista"))) throw ex;
            throw new IOException("No se pudo abrir el ZIP de pista: " + ex.getMessage(), ex);
        }
    }

    static File importTrackArchive(Context context, File archive) throws IOException {
        final String manifestPath;
        final String trackPrefix;
        final String parentPrefix;
        final TrackManifest manifest;
        final Map<String, ZipEntry> archiveEntries = new HashMap<>();
        final long[] expanded = {0L};
        final long[] nextSpaceCheck = {0L};

        if (!looksLikeTrackArchive(archive)) throw new IOException("No se encontró un manifiesto .dkrmap/manifest.json válido.");
        try (ZipFile zip = new ZipFile(archive)) {
            manifestPath = findManifestPath(zip);
            trackPrefix = manifestPath.substring(0, manifestPath.length() - "manifest.json".length());
            int slash = trackPrefix.lastIndexOf('/', Math.max(0, trackPrefix.length() - 2));
            parentPrefix = slash < 0 ? "" : trackPrefix.substring(0, slash + 1);
            Enumeration<? extends ZipEntry> iterator = zip.entries();
            while (iterator.hasMoreElements()) {
                ZipEntry entry = iterator.nextElement();
                String safe = safeZipName(entry.getName(), entry.isDirectory());
                String key = safe.toLowerCase(Locale.ROOT);
                if (archiveEntries.put(key, entry) != null) throw new IOException("El ZIP contiene rutas duplicadas o ambiguas: " + safe);
            }
            ZipEntry manifestEntry = archiveEntries.get(manifestPath.toLowerCase(Locale.ROOT));
            if (manifestEntry == null || manifestEntry.isDirectory()) throw new IOException("No se pudo leer manifest.json de la pista.");
            manifest = parseManifest(readBounded(zip.getInputStream(manifestEntry), MAX_TRACK_MANIFEST_BYTES,
                "manifest.json"));
            validateArchivePayloads(zip, archiveEntries, trackPrefix, parentPrefix, manifest);
        }

        File tracksRoot = directory(context);
        File modsRoot = ContentPackManager.directory(context);
        if (!tracksRoot.isDirectory() && !tracksRoot.mkdirs() && !tracksRoot.isDirectory()) {
            throw new IOException("No se pudo crear custom-tracks/.");
        }
        if (!modsRoot.isDirectory() && !modsRoot.mkdirs() && !modsRoot.isDirectory()) {
            throw new IOException("No se pudo crear mods/ para los recursos de textura asociados.");
        }
        File finalDirectory = new File(tracksRoot, manifest.id + ".dkrmap");
        if (finalDirectory.exists()) throw new IOException("La pista '" + manifest.name + "' ya está instalada. Retírala de Pistas antes de volver a importarla.");

        boolean hasHdCompanion = manifest.hdFile != null && hasHdCompanion(archive, parentPrefix, manifest.hdFile);
        File finalHd = hasHdCompanion ? new File(modsRoot, hdFileName(manifest.id)) : null;
        File finalHdOwner = hasHdCompanion ? hdOwnerMarker(tracksRoot, manifest.id) : null;
        if (finalHd != null && (finalHd.exists() || finalHdOwner.exists())) {
            throw new IOException("Ya existe un paquete HD o una asociación anterior para " + manifest.id + "; revisa Texturas/Pistas antes de importar de nuevo.");
        }
        String nonce = Long.toHexString(System.nanoTime());
        File stagingDirectory = new File(tracksRoot, "." + manifest.id + "-" + nonce + ".part");
        File stagingHd = finalHd == null ? null : new File(modsRoot, "." + manifest.id + "-hd-" + nonce + ".part.zip");
        File stagingHdOwner = finalHdOwner == null ? null : new File(tracksRoot, "." + manifest.id + "-hd-owner-" + nonce + ".part");
        try {
            if (!stagingDirectory.mkdir()) throw new IOException("No se pudo preparar el directorio temporal de la pista.");
            try (ZipFile zip = new ZipFile(archive)) {
                Enumeration<? extends ZipEntry> iterator = zip.entries();
                byte[] buffer = new byte[16384];
                while (iterator.hasMoreElements()) {
                    ZipEntry entry = iterator.nextElement();
                    String safe = safeZipName(entry.getName(), entry.isDirectory());
                    if (entry.isDirectory() || !safe.startsWith(trackPrefix)) continue;
                    String relative = safe.substring(trackPrefix.length());
                    if (relative.isEmpty()) continue;
                    File destination = safeChild(stagingDirectory, relative);
                    File parent = destination.getParentFile();
                    if (parent != null && !parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory()) {
                        throw new IOException("No se pudo crear una carpeta interna de la pista.");
                    }
                    long entryTotal = 0;
                    try (InputStream input = new BufferedInputStream(zip.getInputStream(entry));
                         OutputStream output = new BufferedOutputStream(new FileOutputStream(destination))) {
                        int read;
                        while ((read = input.read(buffer)) != -1) {
                            entryTotal += read;
                            expanded[0] += read;
                            if (entryTotal > MAX_ENTRY_BYTES) {
                                throw new IOException("El recurso individual de la pista supera el máximo compatible de 192 MiB: " + relative);
                            }
                            if (expanded[0] >= nextSpaceCheck[0]) {
                                ContentPackManager.ensureAvailableSpace(tracksRoot, read, "instalar los recursos de la pista");
                                nextSpaceCheck[0] = expanded[0] + ContentPackManager.SPACE_CHECK_INTERVAL_BYTES;
                            }
                            output.write(buffer, 0, read);
                        }
                    }
                }
            }
            validateInstalledDirectory(stagingDirectory, manifest, true);

            if (stagingHd != null) {
                ZipEntry hdEntry;
                try (ZipFile zip = new ZipFile(archive)) {
                    hdEntry = findHdCompanionEntry(zip, parentPrefix, manifest.hdFile);
                    if (hdEntry == null || hdEntry.isDirectory()) throw new IOException("No se pudo localizar el ZIP HD asociado declarado por la pista.");
                    if (hdEntry.getSize() <= 0) throw new IOException("El ZIP HD asociado está vacío o no es válido.");
                    try (InputStream input = new BufferedInputStream(zip.getInputStream(hdEntry));
                         OutputStream output = new BufferedOutputStream(new FileOutputStream(stagingHd))) {
                        ContentPackManager.copyWithSpaceGuard(input, output, modsRoot, "copiar el ZIP HD asociado");
                        output.flush();
                    }
                }
                validateHdArchive(stagingHd, manifest);
                writeHdOwnerMarker(stagingHdOwner, manifest);
            }

            if (!stagingDirectory.renameTo(finalDirectory)) throw new IOException("No se pudo publicar la pista validada.");
            if (stagingHd != null && !stagingHd.renameTo(finalHd)) {
                deleteTree(finalDirectory);
                throw new IOException("No se pudo instalar el ZIP HD asociado; se revirtió la instalación de la pista.");
            }
            if (stagingHdOwner != null && !stagingHdOwner.renameTo(finalHdOwner)) {
                if (finalHd != null && finalHd.exists()) finalHd.delete();
                deleteTree(finalDirectory);
                throw new IOException("No se pudo guardar la asociación del ZIP HD; se revirtió la instalación de la pista.");
            }
            return finalDirectory;
        } finally {
            if (stagingDirectory.exists()) deleteTree(stagingDirectory);
            if (stagingHd != null && stagingHd.exists()) stagingHd.delete();
            if (stagingHdOwner != null && stagingHdOwner.exists()) stagingHdOwner.delete();
        }
    }

    static List<TrackInfo> listTracks(Context context) {
        ArrayList<TrackInfo> tracks = new ArrayList<>();
        File root = directory(context);
        File[] children = root.listFiles();
        if (children == null) return tracks;
        for (File child : children) {
            if (!child.isDirectory() || !child.getName().toLowerCase(Locale.ROOT).endsWith(".dkrmap")) continue;
            try {
                TrackManifest manifest = readManifestFromDirectory(child);
                validateInstalledDirectory(child, manifest, false);
                boolean hdInstalled = isManagedHdCompanion(context, manifest);
                tracks.add(new TrackInfo(manifest.id, manifest.name, manifest.author,
                    manifest.schemaVersion, manifest.customTextureCount, manifest.musicFile != null,
                    manifest.hdFile != null, hdInstalled, child));
            } catch (Exception ignored) {
                // A damaged track is not made selectable in the catalogue. It remains on disk
                // so the user can inspect or remove the directory rather than losing content.
            }
        }
        Collections.sort(tracks, new Comparator<TrackInfo>() {
            @Override public int compare(TrackInfo a, TrackInfo b) {
                int byName = a.name.compareToIgnoreCase(b.name);
                return byName != 0 ? byName : a.id.compareToIgnoreCase(b.id);
            }
        });
        return tracks;
    }

    static void removeTrack(Context context, TrackInfo track) throws IOException {
        if (track == null || track.directory == null) throw new IOException("No se seleccionó una pista válida.");
        File root = directory(context).getCanonicalFile();
        File target = track.directory.getCanonicalFile();
        if (!root.equals(target.getParentFile()) || !target.getName().toLowerCase(Locale.ROOT).endsWith(".dkrmap")) {
            throw new IOException("La ruta de la pista no pertenece a custom-tracks/.");
        }
        TrackManifest manifest = readManifestFromDirectory(target);
        boolean ownsHd = isManagedHdCompanion(context, manifest);
        File marker = hdOwnerMarker(root, track.id);
        if (!deleteTree(target)) throw new IOException("No se pudo retirar la carpeta de la pista.");
        File hd = new File(ContentPackManager.directory(context), hdFileName(track.id)).getCanonicalFile();
        File modsRoot = ContentPackManager.directory(context).getCanonicalFile();
        boolean hdDeleteFailed = ownsHd && modsRoot.equals(hd.getParentFile()) && hd.isFile() && !hd.delete();
        boolean markerDeleteFailed = root.equals(marker.getParentFile()) && marker.isFile() && !marker.delete();
        if (hdDeleteFailed) throw new IOException("La pista se retiró, pero no se pudo borrar su ZIP HD asociado: " + hd.getName());
        if (markerDeleteFailed) throw new IOException("La pista se retiró, pero no se pudo borrar su marcador de asociación HD.");
    }

    static boolean isInstalledTrackDirectory(File file) {
        return file != null && file.isDirectory() && file.getName().toLowerCase(Locale.ROOT).endsWith(".dkrmap");
    }

    private static void validateArchivePayloads(ZipFile zip, Map<String, ZipEntry> entries,
                                                String trackPrefix, String parentPrefix,
                                                TrackManifest manifest) throws IOException {
        Set<String> payloadPaths = new HashSet<>();
        boolean header = false, model = false, objectMap = false;
        int textureCount = 0;
        for (TrackEntry add : manifest.adds) {
            String full = trackPrefix + add.file;
            ZipEntry entry = entries.get(full.toLowerCase(Locale.ROOT));
            if (entry == null || entry.isDirectory()) throw new IOException("Falta el recurso declarado por la pista: " + add.file);
            if (entry.getSize() > MAX_ENTRY_BYTES) throw new IOException("El recurso supera el límite seguro: " + add.file);
            if (!payloadPaths.add(add.file.toLowerCase(Locale.ROOT))) throw new IOException("El manifiesto declara dos veces el recurso " + add.file + ".");
            if ("LEVEL_HEADERS".equals(add.section)) {
                header = true;
                if (entry.getSize() >= 0 && (entry.getSize() < 0xC8 || entry.getSize() > 4096)) {
                    throw new IOException("header.bin tiene un tamaño incompatible (se esperaba 200–4096 bytes).");
                }
            } else if ("LEVEL_MODELS".equals(add.section)) {
                model = true;
                if (entry.getSize() == 0) throw new IOException("model.bin está vacío.");
            } else if ("LEVEL_OBJECT_MAPS".equals(add.section)) {
                objectMap = true;
            } else if ("TEXTURES_3D".equals(add.section)) {
                textureCount++;
            }
        }
        if (!header || !model || !objectMap || textureCount == 0) {
            throw new IOException("El .dkrmap debe declarar header.bin, model.bin, al menos un mapa de objetos y una textura 3D.");
        }
        manifest.customTextureCount = textureCount;

        if (manifest.musicFile != null) {
            ZipEntry music = entries.get((trackPrefix + manifest.musicFile).toLowerCase(Locale.ROOT));
            if (music == null || music.isDirectory()) throw new IOException("Falta la música declarada: " + manifest.musicFile);
            if (music.getSize() >= 0 && music.getSize() != manifest.musicBytes) throw new IOException("El tamaño de la música no coincide con manifest.json.");
            if (manifest.musicBytes > MAX_ENTRY_BYTES) throw new IOException("La música supera el límite de tamaño seguro.");
            String actual = sha256(zip.getInputStream(music), MAX_ENTRY_BYTES);
            if (!manifest.musicSha256.equalsIgnoreCase(actual)) throw new IOException("La huella SHA-256 de la música no coincide con manifest.json.");
        }

        if (manifest.hdFile != null) {
            String hdPath = safeRelativePath(manifest.hdFile, "hdTexturePack.file");
            ZipEntry hd = findHdCompanionEntry(zip, parentPrefix, hdPath);
            // A track can be imported without its optional companion ZIP; the UI
            // will expose its missing state and users can retain the track data.
            // When present, it must fit the archive cap and pass digest/identity checks.
            if (hd != null && (hd.isDirectory() || hd.getSize() == 0)) {
                throw new IOException("El ZIP HD asociado está vacío o no es un archivo válido.");
            }
        }
    }

    private static void validateHdArchive(File archive, TrackManifest manifest) throws IOException {
        int kinds = ContentPackManager.classify(archive);
        if ((kinds & ContentPackManager.KIND_TEXTURE) == 0) {
            throw new IOException("El ZIP HD asociado no contiene texturas Rice / GLideN64 reconocidas.");
        }
        try (ZipFile zip = new ZipFile(archive)) {
            ZipEntry metadata = findEntry(zip, "dkr-r-track.json");
            if (metadata == null || metadata.isDirectory()) throw new IOException("El ZIP HD no contiene dkr-r-track.json para vincularlo a la pista.");
            JSONObject json;
            try { json = new JSONObject(new String(readBounded(zip.getInputStream(metadata), MAX_TRACK_MANIFEST_BYTES, "dkr-r-track.json"), StandardCharsets.UTF_8)); }
            catch (JSONException ex) { throw new IOException("dkr-r-track.json no es JSON válido.", ex); }
            String trackId = json.optString("track", "").trim();
            String digest = json.optString("textureDigest", "").trim();
            if (!manifest.id.equalsIgnoreCase(trackId)) throw new IOException("El ZIP HD pertenece a otra pista (track no coincide).");
            if (!manifest.hdTextureDigest.equalsIgnoreCase(digest)) throw new IOException("La huella textureDigest del ZIP HD no coincide con manifest.json.");
            int textureFiles = 0;
            Enumeration<? extends ZipEntry> iterator = zip.entries();
            int entries = 0;
            while (iterator.hasMoreElements()) {
                ZipEntry entry = iterator.nextElement();
                if (++entries > MAX_TRACK_ENTRIES) throw new IOException("El ZIP HD contiene demasiadas entradas.");
                String safe = safeZipName(entry.getName(), entry.isDirectory());
                if (!entry.isDirectory() && isRiceTextureName(basename(safe))) textureFiles++;
            }
            if (textureFiles == 0) throw new IOException("El ZIP HD declara metadata, pero no contiene PNG Rice utilizables.");
        }
    }

    private static TrackManifest parseManifest(byte[] bytes) throws IOException {
        try {
            JSONObject root = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            TrackManifest out = new TrackManifest();
            out.schemaVersion = root.optInt("schemaVersion", 1);
            if (out.schemaVersion != 1 && out.schemaVersion != 2) throw new IOException("schemaVersion de .dkrmap no compatible: " + out.schemaVersion + ".");
            out.id = root.optString("id", "").trim().toLowerCase(Locale.ROOT);
            if (!out.id.matches("[a-z0-9][a-z0-9._-]{0,63}")) throw new IOException("El id de la pista debe usar solo letras ASCII, números, punto, guion o guion bajo.");
            out.name = cleanRequired(root.optString("name", ""), "name", 128);
            out.author = cleanOptional(root.optString("author", ""), 64);
            JSONArray adds = root.optJSONArray("adds");
            if (adds == null || adds.length() == 0 || adds.length() > 4096) throw new IOException("El manifiesto no contiene una lista adds válida.");
            Set<String> knownPaths = new HashSet<>();
            for (int index = 0; index < adds.length(); index++) {
                JSONObject row = adds.optJSONObject(index);
                if (row == null) throw new IOException("Entrada adds #" + index + " no es un objeto JSON.");
                String section = row.optString("section", "").trim();
                if (!ALLOWED_SECTIONS.contains(section)) throw new IOException("Sección de pista no permitida: " + section);
                String file = safeRelativePath(row.optString("file", ""), "adds.file");
                if (!knownPaths.add(file.toLowerCase(Locale.ROOT))) throw new IOException("El manifiesto repite el recurso " + file + ".");
                out.adds.add(new TrackEntry(section, file));
                if ("TEXTURES_3D".equals(section)) out.customTextureCount++;
            }
            if (out.schemaVersion == 2) {
                JSONObject music = root.optJSONObject("music");
                if (music == null) throw new IOException("schemaVersion 2 requiere el descriptor music.");
                String format = music.optString("format", "");
                if (!"audio-stream-v1".equals(format) && !"dkr-alcseq-v1".equals(format)) throw new IOException("Formato de música .dkrmap no compatible: " + format);
                out.musicFile = safeRelativePath(music.optString("file", ""), "music.file");
                out.musicBytes = music.optLong("bytes", -1L);
                out.musicSha256 = music.optString("sha256", "").trim().toLowerCase(Locale.ROOT);
                if (out.musicBytes <= 0 || !out.musicSha256.matches("[0-9a-f]{64}")) throw new IOException("Descriptor music requiere bytes y SHA-256 válidos.");
                if ("audio-stream-v1".equals(format)) {
                    String codec = music.optString("codec", "").toLowerCase(Locale.ROOT);
                    if (!("mp3".equals(codec) || "wav".equals(codec))) throw new IOException("Codec de música de pista no compatible.");
                }
            }
            JSONObject hd = root.optJSONObject("hdTexturePack");
            if (hd != null) {
                out.hdFile = safeRelativePath(hd.optString("file", ""), "hdTexturePack.file");
                out.hdTextureDigest = hd.optString("textureDigest", "").trim().toLowerCase(Locale.ROOT);
                if (!out.hdTextureDigest.matches("[0-9a-f]{16}")) throw new IOException("hdTexturePack.textureDigest debe tener 16 dígitos hexadecimales.");
            }
            return out;
        } catch (JSONException ex) {
            throw new IOException("manifest.json de la pista no es JSON válido.", ex);
        }
    }

    private static void validateInstalledDirectory(File root, TrackManifest manifest, boolean verifyMusicHash) throws IOException {
        File canonicalRoot = root.getCanonicalFile();
        for (TrackEntry add : manifest.adds) {
            File payload = safeChild(canonicalRoot, add.file);
            if (!payload.isFile()) throw new IOException("Falta el recurso instalado " + add.file);
            if (payload.length() > MAX_ENTRY_BYTES) throw new IOException("El recurso instalado es demasiado grande: " + add.file);
        }
        if (manifest.musicFile != null) {
            File music = safeChild(canonicalRoot, manifest.musicFile);
            if (!music.isFile() || music.length() != manifest.musicBytes) throw new IOException("La música de la pista no coincide con su manifiesto.");
            if (verifyMusicHash && !manifest.musicSha256.equalsIgnoreCase(sha256(new FileInputStream(music), MAX_ENTRY_BYTES))) {
                throw new IOException("La huella SHA-256 de la música instalada no coincide.");
            }
        }
    }

    private static TrackManifest readManifestFromDirectory(File directory) throws IOException {
        File manifestFile = safeChild(directory, "manifest.json");
        if (!manifestFile.isFile() || manifestFile.length() <= 0 || manifestFile.length() > MAX_TRACK_MANIFEST_BYTES) {
            throw new IOException("manifest.json no está disponible o supera el límite.");
        }
        try (InputStream input = new FileInputStream(manifestFile)) {
            byte[] bytes = readBounded(input, MAX_TRACK_MANIFEST_BYTES, "manifest.json");
            TrackManifest manifest = parseManifest(bytes);
            if (!directory.getName().equalsIgnoreCase(manifest.id + ".dkrmap")) throw new IOException("El id del directorio no coincide con manifest.json.");
            return manifest;
        }
    }

    private static String findManifestPath(ZipFile zip) throws IOException {
        String result = null;
        Enumeration<? extends ZipEntry> iterator = zip.entries();
        while (iterator.hasMoreElements()) {
            ZipEntry entry = iterator.nextElement();
            String safe = safeZipName(entry.getName(), entry.isDirectory());
            if (!entry.isDirectory() && safe.toLowerCase(Locale.ROOT).endsWith(".dkrmap/manifest.json")) {
                if (result != null) throw new IOException("El ZIP contiene más de una pista .dkrmap; importa una pista por archivo.");
                result = safe;
            }
        }
        if (result == null) throw new IOException("No se encontró manifest.json de una pista .dkrmap.");
        return result;
    }

    private static File hdOwnerMarker(File root, String id) {
        return new File(root, id + ".hd-owner");
    }

    private static void writeHdOwnerMarker(File file, TrackManifest manifest) throws IOException {
        if (file == null || manifest.hdFile == null || manifest.hdTextureDigest == null) {
            throw new IOException("No se pudo preparar el marcador del ZIP HD asociado.");
        }
        byte[] data = (manifest.id + "\n" + manifest.hdTextureDigest + "\n" + hdFileName(manifest.id) + "\n")
            .getBytes(StandardCharsets.UTF_8);
        try (FileOutputStream output = new FileOutputStream(file)) {
            output.write(data);
            output.flush();
            output.getFD().sync();
        }
    }

    private static boolean isManagedHdCompanion(Context context, TrackManifest manifest) {
        if (manifest == null || manifest.hdFile == null || manifest.hdTextureDigest == null) return false;
        File root = directory(context);
        File marker = hdOwnerMarker(root, manifest.id);
        File archive = new File(ContentPackManager.directory(context), hdFileName(manifest.id));
        if (!marker.isFile() || !archive.isFile()) return false;
        try (InputStream input = new FileInputStream(marker)) {
            String[] fields = new String(readBounded(input, 512, "marcador HD"), StandardCharsets.UTF_8).split("\n");
            return fields.length >= 3 && manifest.id.equals(fields[0]) &&
                manifest.hdTextureDigest.equalsIgnoreCase(fields[1]) && hdFileName(manifest.id).equals(fields[2]);
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean hasHdCompanion(File archive, String parentPrefix, String hdFile) throws IOException {
        try (ZipFile zip = new ZipFile(archive)) {
            ZipEntry entry = findHdCompanionEntry(zip, parentPrefix, hdFile);
            return entry != null && !entry.isDirectory();
        }
    }

    private static ZipEntry findHdCompanionEntry(ZipFile zip, String parentPrefix, String hdFile) throws IOException {
        String safe = safeRelativePath(hdFile, "hdTexturePack.file");
        ZipEntry nearby = findEntry(zip, parentPrefix + safe);
        if (nearby != null) return nearby;
        // DKR-R finds a companion beside the .dkrmap first, then at the package root.
        if (!parentPrefix.isEmpty()) return findEntry(zip, safe);
        return null;
    }

    private static ZipEntry findEntry(ZipFile zip, String wantedPath) throws IOException {
        String wanted = safeZipName(wantedPath, false).toLowerCase(Locale.ROOT);
        ZipEntry found = null;
        Enumeration<? extends ZipEntry> iterator = zip.entries();
        while (iterator.hasMoreElements()) {
            ZipEntry entry = iterator.nextElement();
            String safe = safeZipName(entry.getName(), entry.isDirectory());
            if (safe.toLowerCase(Locale.ROOT).equals(wanted)) {
                if (found != null) throw new IOException("El ZIP contiene una ruta ambigua: " + wantedPath);
                found = entry;
            }
        }
        return found;
    }

    private static byte[] readBounded(InputStream input, int limit, String label) throws IOException {
        try (InputStream in = new BufferedInputStream(input); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                if (out.size() + read > limit) throw new IOException(label + " supera el límite seguro de " + limit + " bytes.");
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        }
    }

    private static String sha256(InputStream input, long limit) throws IOException {
        try (InputStream in = new BufferedInputStream(input)) {
            MessageDigest digest;
            try { digest = MessageDigest.getInstance("SHA-256"); }
            catch (NoSuchAlgorithmException ex) { throw new IOException("SHA-256 no está disponible en este sistema.", ex); }
            byte[] buffer = new byte[16384];
            long total = 0;
            int read;
            while ((read = in.read(buffer)) != -1) {
                total += read;
                if (total > limit) throw new IOException("El archivo supera el límite seguro de verificación SHA-256.");
                digest.update(buffer, 0, read);
            }
            StringBuilder out = new StringBuilder(64);
            for (byte value : digest.digest()) out.append(String.format(Locale.ROOT, "%02x", value & 0xff));
            return out.toString();
        }
    }

    private static String safeZipName(String raw, boolean directory) throws IOException {
        if (raw == null || raw.isEmpty()) throw new IOException("Ruta insegura en el ZIP: nombre vacío.");
        String name = raw.replace('\\', '/');
        if (name.startsWith("/") || name.indexOf(':') >= 0 || name.indexOf('\0') >= 0) throw new IOException("Ruta insegura en el ZIP: " + raw);
        String check = directory && name.endsWith("/") ? name.substring(0, name.length()-1) : name;
        if (check.isEmpty()) throw new IOException("Ruta insegura en el ZIP: " + raw);
        String[] parts = check.split("/", -1);
        for (String part : parts) if (part.isEmpty() || part.equals(".") || part.equals("..")) throw new IOException("Ruta insegura en el ZIP: " + raw);
        if (directory && !name.endsWith("/")) name += "/";
        return name;
    }

    private static String safeRelativePath(String raw, String label) throws IOException {
        if (raw == null || raw.trim().isEmpty()) throw new IOException(label + " está vacío.");
        String value = raw.trim();
        if (value.indexOf('\\') >= 0) throw new IOException(label + " debe usar rutas relativas con '/'.");
        String safe = safeZipName(value, false);
        if (safe.endsWith("/")) throw new IOException(label + " no puede ser una carpeta.");
        return safe;
    }

    private static File safeChild(File root, String relative) throws IOException {
        String safe = safeRelativePath(relative, "ruta de recurso");
        File canonicalRoot = root.getCanonicalFile();
        File target = new File(canonicalRoot, safe.replace('/', File.separatorChar)).getCanonicalFile();
        String rootPrefix = canonicalRoot.getPath() + File.separator;
        if (!target.getPath().startsWith(rootPrefix)) throw new IOException("Ruta de recurso fuera del directorio de pista: " + relative);
        return target;
    }

    private static String cleanRequired(String value, String field, int max) throws IOException {
        String clean = value == null ? "" : value.trim();
        if (clean.isEmpty() || clean.length() > max) throw new IOException(field + " está vacío o supera " + max + " caracteres.");
        return clean;
    }

    private static String cleanOptional(String value, int max) throws IOException {
        String clean = value == null ? "" : value.trim();
        if (clean.length() > max) throw new IOException("author supera " + max + " caracteres.");
        return clean;
    }

    private static String basename(String path) {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? path : path.substring(slash + 1);
    }

    private static boolean isRiceTextureName(String name) {
        if (name == null || !name.toLowerCase(Locale.ROOT).endsWith(".png")) return false;
        return name.matches("(?i).+#[0-9a-f]{8}#[0-9]+#[0-9]+(?:#[0-9a-f]{1,8})?_(?:all|rgb|a)\\.png");
    }

    private static String hdFileName(String id) { return id + "-hd.zip"; }

    private static boolean deleteTree(File file) {
        if (file == null || !file.exists()) return true;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) if (!deleteTree(child)) return false;
        }
        return file.delete();
    }
}
