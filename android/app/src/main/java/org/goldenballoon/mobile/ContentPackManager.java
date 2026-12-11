package org.goldenballoon.mobile;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.Enumeration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Safe importer for native Golden Balloon content packs.
 *
 * It never extracts archive entries to the filesystem. Native ZIP packs with a
 * single outer folder are repacked in-stream so pack.ini becomes a root entry,
 * which is the exact layout used by the runtime registry. Texture packs retain
 * their paths and are read-only at runtime. Binary ROM patches are rejected:
 * they cannot be converted into native content without the exact base ROM.
 */
final class ContentPackManager {
    static final int KIND_MOD = 1;
    static final int KIND_TEXTURE = 2;
    static final int KIND_TRACK = 4;
    // No fixed cap on the compressed ZIP's total size: high-resolution packs can
    // legitimately be much larger than 256 MiB. Imports are streamed to private
    // storage and stop before exhausting the device's available space.
    private static final long MIN_REMAINING_STORAGE_BYTES = 32L * 1024L * 1024L;
    static final long SPACE_CHECK_INTERVAL_BYTES = 4L * 1024L * 1024L;
    private static final int MAX_ARCHIVE_ENTRIES = 100000;
    private static final long NATIVE_MAX_SINGLE_ENTRY_BYTES = 256L * 1024L * 1024L;

    private ContentPackManager() {}

    static File directory(Context context) {
        return new File(context.getFilesDir(), "mods");
    }

    interface ProgressListener {
        void onProgress(String stage, long currentBytes, long totalBytes);
    }

    static File importZip(Context context, Uri uri) throws IOException {
        return importZip(context, uri, null);
    }

    static File importZip(Context context, Uri uri, ProgressListener progress) throws IOException {
        if (uri == null) throw new IOException("No se seleccionó un archivo.");
        ContentResolver resolver = context.getContentResolver();
        String displayName = queryDisplayName(resolver, uri);
        long declaredSourceBytes = queryDeclaredSize(resolver, uri);
        reportProgress(progress, "Copiando al almacenamiento privado", 0L, declaredSourceBytes);
        String lowerDisplayName = displayName == null ? "" : displayName.toLowerCase(Locale.ROOT);
        boolean dkrMapFile = lowerDisplayName.endsWith(".dkrmap");
        boolean zipFile = lowerDisplayName.endsWith(".zip");
        if (!dkrMapFile && !zipFile) {
            throw new IOException("Formato no compatible. Importa un ZIP con pack.ini, texturas Rice / GLideN64 o una pista DKR-R .dkrmap. Los parches Xdelta/BPS/IPS no son paquetes instalables.");
        }
        File root = directory(context);
        if (!root.isDirectory() && !root.mkdirs() && !root.isDirectory()) {
            throw new IOException("No se pudo crear la carpeta privada mods/.");
        }
        File temporary = new File(root, ".gb-import-" + Long.toHexString(System.nanoTime()) + ".part");
        try {
            try (InputStream input = resolver.openInputStream(uri);
                 FileOutputStream output = new FileOutputStream(temporary)) {
                if (input == null) throw new IOException("No se pudo leer el archivo seleccionado.");
                copyWithSpaceGuard(input, output, root, "copiar el paquete", progress, declaredSourceBytes);
                output.flush();
                output.getFD().sync();
            }
            return installStaged(context, temporary, displayName, progress);
        } finally {
            deleteIfPresent(temporary);
        }
    }

    /**
     * Install a package that is already staged as a local file (store
     * download, scanned mods folder, universal installer). The staged file
     * is consumed: moved into mods/ on success, deleted on failure. Native
     * packs, texture packs and DKR-R tracks are classified by content, so
     * the caller never has to know which kind it picked.
     */
    static File installStaged(Context context, File temporary, String displayName,
                              ProgressListener progress) throws IOException {
        if (temporary == null || !temporary.isFile()) {
            throw new IOException("No se encontró el archivo del paquete.");
        }
        String name = displayName == null || displayName.isEmpty() ? temporary.getName() : displayName;
        String lowerName = name.toLowerCase(Locale.ROOT);
        boolean dkrMapFile = lowerName.endsWith(".dkrmap");
        String safeName = name.replaceAll("[^A-Za-z0-9._-]", "_");
        while (safeName.startsWith(".")) safeName = safeName.substring(1);
        if (safeName.isEmpty() || safeName.equalsIgnoreCase(dkrMapFile ? ".dkrmap" : ".zip")) safeName = dkrMapFile ? "GoldenBalloon-Track.dkrmap" : "GoldenBalloon-Pack.zip";
        String requiredSuffix = dkrMapFile ? ".dkrmap" : ".zip";
        if (!safeName.toLowerCase(Locale.ROOT).endsWith(requiredSuffix)) safeName += requiredSuffix;

        File root = directory(context);
        if (!root.isDirectory() && !root.mkdirs() && !root.isDirectory()) {
            throw new IOException("No se pudo crear la carpeta privada mods/.");
        }
        File normalized = null;
        File packageToInstall = temporary;
        try {
            rejectRomPatchArchive(temporary);
            reportProgress(progress, "Verificando CRC de los recursos ZIP", 0L, declaredExpandedSize(temporary));
            verifyArchiveEntryCrcs(temporary, progress);
            reportProgress(progress, "Clasificando contenido", 0L, 1L);
            // DKR-R custom tracks are a separate content type: validate and stage them
            // outside mods/ so the runtime never mistakes a .dkrmap for a native pack.
            if (DkrTrackPackManager.looksLikeTrackArchive(temporary)) {
                return DkrTrackPackManager.importTrackArchive(context, temporary);
            }
            if (dkrMapFile) {
                throw new IOException("El archivo .dkrmap no contiene una pista DKR-R válida. Comprueba que incluya la carpeta de pista y manifest.json.");
            }
            normalized = normalizeWrappedNativePack(temporary, root);
            if (normalized != null) {
                packageToInstall = normalized;
                reportProgress(progress, "Verificando ZIP normalizado", 0L, declaredExpandedSize(packageToInstall));
                verifyArchiveEntryCrcs(packageToInstall, progress);
            }

            reportProgress(progress, "Leyendo manifiesto y compatibilidad", 0L, 1L);
            Inspection inspection = inspect(packageToInstall, progress);
            int kinds = inspection.kinds;
            if (kinds == 0) {
                if (inspection.hasRt64Database) {
                    throw new IOException("Este ZIP contiene rt64.json (formato nativo RT64 de DKR-R), que el motor actual de Golden Balloon no carga directamente. Importa una conversión Rice/GLideN64 con PNG identificados por CRC o un paquete nativo con pack.ini; los archivos de este ZIP no se han instalado ni alterado.");
                }
                throw new IOException("El ZIP no contiene pack.ini en la raíz ni texturas Rice / GLideN64 reconocidas. Los archivos auxiliares de un paquete reconocido se conservan, pero por sí solos no se pueden activar.");
            }

            String stem = safeName.substring(0, safeName.length() - 4);
            File destination = new File(root, safeName);
            int suffix = 1;
            while (destination.exists()) {
                destination = new File(root, stem + "_" + suffix++ + ".zip");
            }
            if (!packageToInstall.renameTo(destination)) {
                throw new IOException("No se pudo guardar el paquete en mods/.");
            }
            try {
                // The ZIP has passed CRC verification; save the SHA-256 outside
                // the native pack scan so later edits/corruption are detected.
                recordInstalledFingerprint(context, destination, inspection.sha256);
            } catch (IOException integrityWriteError) {
                deleteIfPresent(destination);
                throw integrityWriteError;
            }
            reportProgress(progress, "Paquete instalado y huella SHA-256 guardada", 1L, 1L);
            return destination;
        } finally {
            deleteIfPresent(temporary);
            if (normalized != null) deleteIfPresent(normalized);
        }
    }

    static int classify(File file) {
        if (file == null || !file.isFile() || !file.getName().toLowerCase(Locale.ROOT).endsWith(".zip")) return 0;
        try {
            if (DkrTrackPackManager.looksLikeTrackArchive(file)) return KIND_TRACK;
            return classifyZipStrict(file);
        } catch (IOException ignored) { return 0; }
    }

    private static int classifyZipStrict(File file) throws IOException {
        return inspect(file).kinds;
    }

    /** True when the file starts with the VCDIFF (xdelta3) magic bytes. */
    static boolean hasVcdiffMagic(File file) {
        if (file == null || !file.isFile()) return false;
        try (InputStream in = new FileInputStream(file)) {
            byte[] magic = new byte[4];
            int read = 0;
            while (read < magic.length) {
                int n = in.read(magic, read, magic.length - read);
                if (n < 0) return false;
                read += n;
            }
            return (magic[0] & 0xff) == 0xd6 && (magic[1] & 0xff) == 0xc3
                    && (magic[2] & 0xff) == 0xc4 && magic[3] == 0;
        } catch (IOException ignored) {
            return false;
        }
    }

    /**
     * Content sniff for the universal installer: true when this file is a
     * ROM patch (raw VCDIFF, or a ZIP carrying an xdelta/BPS/IPS/UPS patch)
     * and therefore belongs to the Legacy route instead of native packs.
     * Classification is by content, never by the picked file name.
     */
    static boolean looksLikeRomPatch(File file) {
        if (file == null || !file.isFile()) return false;
        if (hasVcdiffMagic(file)) return true;
        try (ZipFile zip = new ZipFile(file)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            int count = 0;
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (++count > MAX_ARCHIVE_ENTRIES) return false;
                if (!entry.isDirectory() && isRomPatchName(entry.getName())) return true;
            }
        } catch (IOException ignored) {
            return false;
        }
        return false;
    }

    /** A source-backed compatibility report used by the Mods / Textures UI. */
    static final class Inspection {
        final int kinds;
        final long archiveBytes;
        final long declaredExpandedBytes;
        final int entryCount;
        final int riceTextures;
        final int pngFiles;
        final int auxiliaryFiles;
        final int oversizedNativeEntries;
        final boolean hasPackIni;
        final boolean hasRt64Database;
        final boolean hasTrackManifest;
        final String manifestName;
        final String manifestVersion;
        final boolean manifestEnabled;
        final int priority;
        final List<String> requires;
        final List<String> conflicts;
        final String sha256;
        final int modelFiles, soundFiles, nativeMusicFiles, characterFiles, trackResourceFiles;

        Inspection(int kinds, long archiveBytes, long declaredExpandedBytes, int entryCount,
                   int riceTextures, int pngFiles, int auxiliaryFiles, int oversizedNativeEntries,
                   int modelFiles, int soundFiles, int nativeMusicFiles, int characterFiles, int trackResourceFiles,
                   boolean hasPackIni, boolean hasRt64Database, boolean hasTrackManifest,
                   String manifestName, String manifestVersion, boolean manifestEnabled,
                   int priority, List<String> requires, List<String> conflicts, String sha256) {
            this.kinds = kinds; this.archiveBytes = archiveBytes;
            this.declaredExpandedBytes = declaredExpandedBytes; this.entryCount = entryCount;
            this.riceTextures = riceTextures; this.pngFiles = pngFiles;
            this.auxiliaryFiles = auxiliaryFiles; this.oversizedNativeEntries = oversizedNativeEntries;
            this.hasPackIni = hasPackIni; this.hasRt64Database = hasRt64Database;
            this.hasTrackManifest = hasTrackManifest;
            this.manifestName=manifestName; this.manifestVersion=manifestVersion;
            this.manifestEnabled=manifestEnabled; this.priority=priority;
            this.requires=requires; this.conflicts=conflicts; this.sha256=sha256;
            this.modelFiles=modelFiles; this.soundFiles=soundFiles; this.nativeMusicFiles=nativeMusicFiles;
            this.characterFiles=characterFiles; this.trackResourceFiles=trackResourceFiles;
        }

        String compatibilitySummary() {
            StringBuilder out = new StringBuilder();
            if ((kinds & KIND_MOD) != 0 && (kinds & KIND_TEXTURE) != 0) {
                out.append("Compatible: pack.ini + texturas Rice/GLideN64");
            } else if ((kinds & KIND_MOD) != 0) {
                out.append("Compatible: mod nativo pack.ini");
            } else if ((kinds & KIND_TEXTURE) != 0) {
                out.append("Compatible: texturas Rice/GLideN64");
            } else if ((kinds & KIND_TRACK) != 0) {
                out.append("Contiene manifiesto DKR-R; revisar la pestaña Pistas");
            } else if (hasRt64Database) {
                out.append("Formato RT64 detectado; este motor no lo aplica directamente");
            } else {
                out.append("No se detectó un formato que el motor pueda aplicar");
            }
            out.append(" · ").append(riceTextures).append(" texturas Rice");
            out.append(" · PNG totales: ").append(pngFiles);
            if (hasPackIni) {
                out.append(" · pack.ini");
                out.append(" · identidad: ").append(manifestName);
                if (!manifestVersion.isEmpty()) out.append(" v").append(manifestVersion);
                out.append(" · prioridad ").append(priority);
                out.append(manifestEnabled ? " · manifiesto habilitado" : " · pack.ini declara enabled=0");
                if (!requires.isEmpty()) out.append(" · requiere: ").append(joinNames(requires));
                if (!conflicts.isEmpty()) out.append(" · conflicto declarado: ").append(joinNames(conflicts));
            }
            if (sha256 != null && !sha256.isEmpty()) out.append(" · SHA-256 ").append(sha256.substring(0, Math.min(16, sha256.length()))).append("…");
            if (hasRt64Database) out.append(" · rt64.json se conserva, pero este motor no aplica el índice RT64");
            if (nativeMusicFiles > 0) out.append(" · ").append(nativeMusicFiles).append(" WAV en music/<id>.wav (punto de extensión nativo)");
            if (soundFiles > 0) out.append(" · ").append(soundFiles).append(" audio(s) detectado(s); los efectos genéricos no tienen cargador externo universal");
            if (modelFiles > 0) out.append(" · ").append(modelFiles).append(" modelo(s) detectado(s); no implica soporte de importación de modelos al runtime");
            if (characterFiles > 0) out.append(" · ").append(characterFiles).append(" archivo(s) en rutas de personaje/corredor");
            if (trackResourceFiles > 0) out.append(" · ").append(trackResourceFiles).append(" recurso(s) de pista");
            if (oversizedNativeEntries > 0) out.append(" · aviso: ").append(oversizedNativeEntries)
                .append(" archivo(s) mayores de 256 MiB no puede(n) ser leídos por el cargador nativo actual");
            if (auxiliaryFiles > 0) out.append(" · ").append(auxiliaryFiles).append(" otros archivos auxiliares conservados");
            return out.toString();
        }
    }

    static Inspection inspect(File file) throws IOException {
        return inspect(file, null);
    }

    static Inspection inspect(File file, ProgressListener progress) throws IOException {
        if (file == null || !file.isFile() || file.length() <= 0) {
            throw new IOException("El paquete no existe o está vacío.");
        }
        boolean hasManifest = false, hasRiceTexture = false, hasRt64 = false, hasTrack = false;
        int entriesSeen = 0, riceCount = 0, pngCount = 0, auxiliaryCount = 0, oversized = 0;
        int modelCount = 0, soundCount = 0, nativeMusicCount = 0, characterCount = 0, trackResourceCount = 0;
        long expanded = 0L;
        PackMetadata metadata = null;
        try (ZipFile zip = new ZipFile(file)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (++entriesSeen > MAX_ARCHIVE_ENTRIES) throw new IOException("El ZIP contiene demasiadas entradas (máximo técnico 100000).");
                String name = safeEntryName(entry.getName(), entry.isDirectory());
                if (isRomPatchName(name)) throw new IOException(unsupportedPatchMessage(name));
                if (entry.isDirectory()) continue;
                long entrySize = entry.getSize();
                if (entrySize > 0) {
                    if (Long.MAX_VALUE - expanded < entrySize) expanded = Long.MAX_VALUE;
                    else expanded += entrySize;
                }
                if (entrySize > NATIVE_MAX_SINGLE_ENTRY_BYTES) oversized++;
                int slash = name.lastIndexOf('/');
                String base = slash >= 0 ? name.substring(slash + 1) : name;
                String lower = name.toLowerCase(Locale.ROOT);
                if (isModelResource(lower)) modelCount++;
                if (isAudioResource(lower)) soundCount++;
                if (lower.matches("^music/[0-9]+\\.wav$")) nativeMusicCount++;
                if (lower.contains("/character/") || lower.startsWith("character/") || lower.contains("/characters/") || lower.startsWith("characters/") ||
                    lower.contains("/racer/") || lower.startsWith("racer/") || lower.contains("/racers/") || lower.startsWith("racers/") ||
                    lower.contains("/driver/") || lower.startsWith("driver/")) characterCount++;
                if (lower.endsWith(".dkrmap") || lower.endsWith("manifest.json") || lower.contains("/track/") || lower.startsWith("track/") ||
                    lower.contains("/tracks/") || lower.startsWith("tracks/")) trackResourceCount++;
                if ("pack.ini".equals(name)) {
                    hasManifest = true;
                    metadata = readPackMetadata(zip, entry);
                }
                if (base.equalsIgnoreCase("rt64.json")) hasRt64 = true;
                if (lower.endsWith(".dkrmap/manifest.json")) hasTrack = true;
                if (base.toLowerCase(Locale.ROOT).endsWith(".png")) pngCount++;
                if (isRiceTextureName(base)) { hasRiceTexture = true; riceCount++; }
                else if (!"pack.ini".equals(name) && !base.equalsIgnoreCase("dkr-r-track.json") && !base.equalsIgnoreCase("rt64.json")) auxiliaryCount++;
            }
        } catch (IOException ex) {
            if (ex.getMessage() != null && (ex.getMessage().startsWith("El ZIP contiene") ||
                ex.getMessage().startsWith("El paquete incluye") || ex.getMessage().startsWith("Ruta insegura"))) throw ex;
            throw new IOException("No se pudo abrir el archivo como un ZIP válido: " + ex.getMessage(), ex);
        }
        int kinds = (hasManifest ? KIND_MOD : 0) | (hasRiceTexture ? KIND_TEXTURE : 0) | (hasTrack ? KIND_TRACK : 0);
        if (file.getName().toLowerCase(Locale.ROOT).endsWith(".dkrmap")) kinds |= KIND_TRACK;
        if (metadata == null) metadata = new PackMetadata(file.getName().substring(0, Math.min(file.getName().length(), 63)), "", true, 100,
            Collections.<String>emptyList(), Collections.<String>emptyList());
        return new Inspection(kinds, file.length(), expanded, entriesSeen, riceCount, pngCount,
            auxiliaryCount, oversized, modelCount, soundCount, nativeMusicCount, characterCount, trackResourceCount,
            hasManifest, hasRt64, hasTrack, metadata.name,
            metadata.version, metadata.enabled, metadata.priority, metadata.requires,
            metadata.conflicts, sha256(file, progress));
    }

    /**
     * Verifies an installed ZIP against its private SHA-256 receipt. Older ZIPs
     * without a receipt are CRC-checked once before their local baseline is saved.
     * Returns a human-readable error instead of throwing for a digest mismatch so
     * the settings screen can keep the item visible but refuse activation.
     */
    static String verifyOrRecordInstalledFingerprint(Context context, File archive,
                                                      String actualSha256) throws IOException {
        File root = directory(context).getCanonicalFile();
        File canonicalArchive = archive.getCanonicalFile();
        if (!root.equals(canonicalArchive.getParentFile()) ||
                !canonicalArchive.getName().toLowerCase(Locale.ROOT).endsWith(".zip")) {
            throw new IOException("El paquete no está en la carpeta privada mods/.");
        }
        if (!isSha256(actualSha256)) throw new IOException("No se pudo calcular una huella SHA-256 válida.");
        File receipt = fingerprintReceipt(root, canonicalArchive.getName());
        if (receipt.isFile()) {
            String expected;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    new java.io.FileInputStream(receipt), StandardCharsets.US_ASCII))) {
                expected = reader.readLine();
            }
            if (!isSha256(expected)) return "El registro local de SHA-256 está dañado; no se activará el paquete.";
            if (!expected.equalsIgnoreCase(actualSha256))
                return "La huella SHA-256 no coincide con la registrada; el paquete no se activará hasta reinstalarlo desde un ZIP íntegro.";
            return null;
        }
        // Compatibility with packs installed before PATCH12: establish a local
        // baseline only after every entry CRC and path has been checked.
        verifyArchiveEntryCrcs(canonicalArchive, null);
        writeFingerprintReceipt(receipt, actualSha256);
        return null;
    }

    private static void recordInstalledFingerprint(Context context, File archive,
                                                  String actualSha256) throws IOException {
        File root = directory(context).getCanonicalFile();
        File canonicalArchive = archive.getCanonicalFile();
        if (!root.equals(canonicalArchive.getParentFile()) ||
                !canonicalArchive.getName().toLowerCase(Locale.ROOT).endsWith(".zip")) {
            throw new IOException("El paquete instalado no está en la carpeta privada mods/.");
        }
        if (!isSha256(actualSha256)) throw new IOException("No se pudo guardar una huella SHA-256 válida.");
        writeFingerprintReceipt(fingerprintReceipt(root, canonicalArchive.getName()), actualSha256);
    }

    private static File fingerprintReceipt(File root, String archiveName) throws IOException {
        File directory = new File(root, ".gb-integrity");
        if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory())
            throw new IOException("No se pudo crear el registro privado de integridad SHA-256.");
        File receipt = new File(directory, archiveName + ".sha256");
        if (!directory.getCanonicalFile().equals(receipt.getCanonicalFile().getParentFile()))
            throw new IOException("Ruta insegura para el registro SHA-256.");
        return receipt;
    }

    private static boolean isSha256(String value) {
        if (value == null || value.length() != 64) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F'))) return false;
        }
        return true;
    }

    private static void writeFingerprintReceipt(File receipt, String sha256) throws IOException {
        File parent = receipt.getParentFile();
        File temporary = new File(parent, receipt.getName() + ".tmp-" + Long.toHexString(System.nanoTime()));
        File previous = new File(parent, receipt.getName() + ".old");
        boolean hadPrevious = false;
        try {
            try (FileOutputStream output = new FileOutputStream(temporary)) {
                output.write((sha256.toLowerCase(Locale.ROOT) + "\n").getBytes(StandardCharsets.US_ASCII));
                output.flush();
                output.getFD().sync();
            }
            if (previous.exists() && !previous.delete()) throw new IOException("No se pudo limpiar una copia anterior del registro SHA-256.");
            if (receipt.exists()) {
                if (!receipt.renameTo(previous)) throw new IOException("No se pudo preparar la actualización del registro SHA-256.");
                hadPrevious = true;
            }
            if (!temporary.renameTo(receipt)) {
                if (hadPrevious) previous.renameTo(receipt);
                throw new IOException("No se pudo guardar el registro SHA-256 de forma atómica.");
            }
            if (previous.exists()) previous.delete();
        } finally {
            deleteIfPresent(temporary);
            if (previous.exists() && !receipt.exists()) previous.renameTo(receipt);
        }
    }

    static void ensureAvailableSpace(File storageRoot, long bytesNeeded, String operation) throws IOException {
        long available = storageRoot.getUsableSpace();
        long reserve = MIN_REMAINING_STORAGE_BYTES;
        if (bytesNeeded < 0 || available < reserve || bytesNeeded > available - reserve) {
            throw new IOException("No hay suficiente espacio libre para " + operation + ". No existe un límite fijo de MiB; libera espacio y vuelve a importar. Se reservan 32 MiB para evitar llenar el almacenamiento.");
        }
    }

    static void copyWithSpaceGuard(InputStream input, OutputStream output, File storageRoot,
                                   String operation) throws IOException {
        copyWithSpaceGuard(input, output, storageRoot, operation, null, -1L);
    }

    static void copyWithSpaceGuard(InputStream input, OutputStream output, File storageRoot,
                                   String operation, ProgressListener progress, long expectedBytes) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        long total = 0L, nextSpaceCheck = 0L, nextProgress = 0L;
        int read;
        while ((read = input.read(buffer)) != -1) {
            if (Long.MAX_VALUE - total < read) throw new IOException("El tamaño del paquete supera el rango admitido por el sistema de archivos.");
            total += read;
            if (total >= nextSpaceCheck) {
                ensureAvailableSpace(storageRoot, read, operation);
                nextSpaceCheck = total + SPACE_CHECK_INTERVAL_BYTES;
            }
            output.write(buffer, 0, read);
            if (total >= nextProgress) {
                reportProgress(progress, "Copiando al almacenamiento privado", total, expectedBytes);
                nextProgress = total + 1024L * 1024L;
            }
        }
        reportProgress(progress, "Copia terminada", total, expectedBytes);
    }

    private static final class PackMetadata {
        final String name, version;
        final boolean enabled;
        final int priority;
        final List<String> requires, conflicts;
        PackMetadata(String name, String version, boolean enabled, int priority,
                     List<String> requires, List<String> conflicts) {
            this.name=name; this.version=version; this.enabled=enabled; this.priority=priority;
            this.requires=requires; this.conflicts=conflicts;
        }
    }

    private static int utf8Length(String value) {
        return value.getBytes(StandardCharsets.UTF_8).length;
    }

    private static PackMetadata readPackMetadata(ZipFile zip, ZipEntry entry) throws IOException {
        byte[] bytes = new byte[8192];
        int used = 0;
        try (InputStream in = zip.getInputStream(entry)) {
            while (used < bytes.length) {
                int n = in.read(bytes, used, bytes.length - used);
                if (n < 0) break;
                used += n;
            }
        }
        if (used >= bytes.length) throw new IOException("pack.ini supera el máximo seguro de 8192 bytes.");
        String text = new String(bytes, 0, used, StandardCharsets.UTF_8);
        Map<String,String> fields = new HashMap<>();
        String section = "";
        int parsedEntries = 0;
        for (String raw : text.split("\\n", -1)) {
            if (utf8Length(raw) >= 128 + 1024 + 4)
                throw new IOException("pack.ini contiene una línea demasiado larga para el parser nativo.");
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith(";") || line.startsWith("#")) continue;
            if (line.startsWith("[")) {
                int close = line.indexOf(']');
                if (close >= 0) {
                    section = line.substring(1, close).trim();
                    if (utf8Length(section) >= 128)
                        throw new IOException("pack.ini contiene una sección demasiado larga para el parser nativo.");
                }
                continue;
            }
            int equals = line.indexOf('=');
            if (equals < 0) continue;
            String key = line.substring(0, equals).trim();
            String value = line.substring(equals + 1).trim();
            String flattenedKey = section.isEmpty() ? key : section + "." + key;
            if (key.isEmpty() || utf8Length(flattenedKey) >= 128 || utf8Length(value) >= 1024)
                throw new IOException("pack.ini contiene una clave o valor que el parser nativo no puede leer.");
            if (++parsedEntries > 128)
                throw new IOException("pack.ini excede las 128 entradas admitidas por el parser nativo.");
            // Match config_ini_parse(): keys are case-sensitive and first occurrence wins.
            if ("pack".equals(section) && !fields.containsKey(key)) fields.put(key, value);
        }
        String name = fields.get("name");
        if (name == null || name.trim().isEmpty() || utf8Length(name) >= 64)
            throw new IOException("pack.ini no tiene un pack.name válido (máximo 63 caracteres).");
        if (name.indexOf(',') >= 0 || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || name.indexOf(':') >= 0)
            throw new IOException("pack.name contiene caracteres que impiden controlar la capa con seguridad.");
        String version = fields.getOrDefault("version", "");
        String author = fields.getOrDefault("author", "");
        if (utf8Length(version) >= 32) throw new IOException("pack.version supera los 31 caracteres admitidos por el cargador nativo.");
        if (utf8Length(author) >= 64) throw new IOException("pack.author supera los 63 caracteres admitidos por el cargador nativo.");
        for (int i=0;i<name.length();i++) { char c=name.charAt(i); if(c<32) throw new IOException("pack.name contiene un carácter de control."); }
        boolean enabled = true;
        String enabledText = fields.get("enabled");
        if (enabledText != null && !enabledText.isEmpty()) {
            if ("0".equals(enabledText)) enabled = false;
            else if (!"1".equals(enabledText)) throw new IOException("pack.enabled debe ser 0 o 1.");
        }
        int priority = 100;
        String priorityText = fields.get("priority");
        if (priorityText != null && !priorityText.isEmpty()) {
            try { priority = Integer.parseInt(priorityText); }
            catch (NumberFormatException e) { throw new IOException("pack.priority debe ser un entero de 0 a 9999."); }
            if (priority < 0 || priority > 9999) throw new IOException("pack.priority debe ser un entero de 0 a 9999.");
        }
        List<String> requires = parseRelationList(fields.get("requires"), "pack.requires");
        List<String> conflicts = parseRelationList(fields.get("conflicts"), "pack.conflicts");
        return new PackMetadata(name, version, enabled, priority, requires, conflicts);
    }

    private static List<String> parseRelationList(String value, String field) throws IOException {
        if (value == null || value.trim().isEmpty()) return Collections.emptyList();
        List<String> result = new ArrayList<>();
        int normalizedLength = 0;
        for (String raw : value.split(",", -1)) {
            String name = raw.trim();
            if (name.isEmpty() || utf8Length(name) >= 64 || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || name.indexOf(':') >= 0)
                throw new IOException(field + " contiene un nombre vacío, inseguro o demasiado largo.");
            for (int i = 0; i < name.length(); i++) {
                if (name.charAt(i) < 32) throw new IOException(field + " contiene caracteres de control.");
            }
            normalizedLength += utf8Length(name) + (result.isEmpty() ? 0 : 1);
            if (normalizedLength >= 256) throw new IOException(field + " supera los 255 caracteres admitidos por el cargador nativo.");
            result.add(name);
        }
        return Collections.unmodifiableList(result);
    }

    private static String joinNames(List<String> names) {
        StringBuilder result = new StringBuilder();
        for (String name : names) { if (result.length() > 0) result.append(", "); result.append(name); }
        return result.toString();
    }

    private static String sha256(File file, ProgressListener progress) throws IOException {
        final MessageDigest digest;
        try { digest = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IOException("SHA-256 no está disponible en Android.", e); }
        byte[] buffer = new byte[64 * 1024];
        long readTotal = 0L, nextProgress = 0L, size = file.length();
        reportProgress(progress, "Calculando SHA-256 del archivo", 0L, size);
        try (InputStream in = new java.io.BufferedInputStream(new java.io.FileInputStream(file))) {
            int n;
            while ((n = in.read(buffer)) != -1) {
                digest.update(buffer, 0, n);
                readTotal += n;
                if (readTotal >= nextProgress) {
                    reportProgress(progress, "Calculando SHA-256 del archivo", readTotal, size);
                    nextProgress = readTotal + 1024L * 1024L;
                }
            }
        }
        StringBuilder hex = new StringBuilder(64);
        for (byte b : digest.digest()) hex.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        reportProgress(progress, "SHA-256 calculado", readTotal, size);
        return hex.toString();
    }

    private static void reportProgress(ProgressListener listener, String stage, long current, long total) {
        if (listener == null) return;
        try { listener.onProgress(stage, current, total); } catch (RuntimeException ignored) { /* UI lifecycle only */ }
    }

    private static long declaredExpandedSize(File file) {
        long total = 0L;
        try (ZipFile zip = new ZipFile(file)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                long size = entries.nextElement().getSize();
                if (size > 0) total = Long.MAX_VALUE - total < size ? Long.MAX_VALUE : total + size;
            }
        } catch (IOException ignored) { return -1L; }
        return total;
    }

    /** Streams all regular entries to validate ZIP CRCs without writing entry paths to disk. */
    private static void verifyArchiveEntryCrcs(File file, ProgressListener progress) throws IOException {
        long totalExpected = declaredExpandedSize(file);
        long verified = 0L, nextReport = 0L;
        byte[] buffer = new byte[64 * 1024];
        Map<String,Boolean> seenPaths = new HashMap<>();
        int manifestEntries = 0;
        try (ZipFile zip = new ZipFile(file)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            int count = 0;
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (++count > MAX_ARCHIVE_ENTRIES) throw new IOException("El ZIP contiene demasiadas entradas (máximo técnico 100000).");
                String safeName = safeEntryName(entry.getName(), entry.isDirectory());
                String pathIdentity = safeName.endsWith("/") ? safeName.substring(0, safeName.length() - 1) : safeName;
                String basename = pathIdentity.substring(pathIdentity.lastIndexOf('/') + 1);
                if ("pack.ini".equals(basename) && ++manifestEntries > 1)
                    throw new IOException("El ZIP contiene más de un pack.ini; no se puede elegir un manifiesto de forma segura.");
                String foldedIdentity = pathIdentity.toLowerCase(Locale.ROOT);
                Boolean priorDirectory = seenPaths.get(foldedIdentity);
                if (priorDirectory != null && (!priorDirectory.booleanValue() || !entry.isDirectory())) {
                    throw new IOException("El ZIP contiene rutas duplicadas o ambiguas: " + safeName);
                }
                if (priorDirectory == null) seenPaths.put(foldedIdentity, entry.isDirectory());
                if (entry.isDirectory()) continue;
                CRC32 crc = new CRC32();
                try (InputStream in = zip.getInputStream(entry)) {
                    int n;
                    while ((n = in.read(buffer)) != -1) {
                        crc.update(buffer, 0, n);
                        if (Long.MAX_VALUE - verified < n) throw new IOException("El tamaño expandido excede el rango numérico soportado.");
                        verified += n;
                        if (verified >= nextReport) {
                            reportProgress(progress, "Verificando CRC de los recursos ZIP", verified, totalExpected);
                            nextReport = verified + 1024L * 1024L;
                        }
                    }
                }
                if (entry.getCrc() >= 0 && crc.getValue() != entry.getCrc())
                    throw new IOException("CRC incorrecto en el recurso ZIP: " + entry.getName());
            }
        } catch (IOException ex) {
            if (ex.getMessage() != null && (ex.getMessage().startsWith("Ruta insegura") ||
                    ex.getMessage().startsWith("El ZIP contiene") || ex.getMessage().startsWith("CRC incorrecto") ||
                    ex.getMessage().startsWith("El tamaño expandido") || ex.getMessage().startsWith("El ZIP contiene rutas duplicadas o ambiguas") || ex.getMessage().startsWith("El ZIP contiene más de un pack.ini"))) throw ex;
            throw new IOException("No se pudo verificar la integridad de los recursos del ZIP: " + ex.getMessage(), ex);
        }
        reportProgress(progress, "CRC de todos los recursos verificado", verified, totalExpected);
    }

    /** Reject ROM patch payloads before they can be misidentified as texture packs. */
    private static void rejectRomPatchArchive(File file) throws IOException {
        try (ZipFile zip = new ZipFile(file)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            int count = 0;
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (++count > MAX_ARCHIVE_ENTRIES) throw new IOException("El ZIP contiene demasiadas entradas.");
                String name = safeEntryName(entry.getName(), entry.isDirectory());
                if (!entry.isDirectory() && isRomPatchName(name)) {
                    throw new IOException(unsupportedPatchMessage(name));
                }
            }
        } catch (IOException ex) {
            if (ex.getMessage() != null && ex.getMessage().startsWith("El paquete incluye")) throw ex;
            if (ex.getMessage() != null && ex.getMessage().startsWith("Ruta insegura")) throw ex;
            throw new IOException("No se pudo abrir el archivo como un ZIP válido: " + ex.getMessage(), ex);
        }
    }

    private static String unsupportedPatchMessage(String name) {
        return "El paquete incluye un parche de ROM (" + name + "), no contenido nativo. Xdelta/BPS/IPS necesita la ROM base exacta y no se puede convertir automáticamente a pack.ini. No se instaló ni modificó ninguna ROM. Importa un ZIP nativo pack.ini o texturas Rice / GLideN64.";
    }

    private static boolean isRomPatchName(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".xdelta") || lower.endsWith(".vcdiff") ||
               lower.endsWith(".bps") || lower.endsWith(".ips") || lower.endsWith(".ups");
    }

    /**
     * Convert a common ZIP shape, OuterFolder/pack.ini, to the runtime's native
     * root-pack.ini shape. Returns null when no wrapped manifest is present.
     * Only one top-level wrapper is accepted; files outside it are never lost.
     */
    private static File normalizeWrappedNativePack(File source, File root) throws IOException {
        String prefix = null;
        boolean rootManifest = false;
        int manifests = 0;
        int entriesSeen = 0;
        try (ZipFile zip = new ZipFile(source)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (++entriesSeen > MAX_ARCHIVE_ENTRIES) throw new IOException("El ZIP contiene demasiadas entradas.");
                String name = safeEntryName(entry.getName(), entry.isDirectory());
                if (entry.isDirectory()) continue;
                if ("pack.ini".equals(name)) rootManifest = true;
                if (name.endsWith("/pack.ini")) {
                    manifests++;
                    int lastSlash = name.lastIndexOf('/');
                    String candidate = name.substring(0, lastSlash + 1);
                    if (candidate.indexOf('/') != candidate.lastIndexOf('/')) {
                        throw new IOException("Solo se normaliza un ZIP con una única carpeta contenedora. Mueve pack.ini y sus recursos a una carpeta de primer nivel.");
                    }
                    prefix = candidate;
                }
            }
        } catch (IOException ex) {
            if (ex.getMessage() != null && (ex.getMessage().startsWith("Solo se normaliza") ||
                    ex.getMessage().startsWith("Ruta insegura") || ex.getMessage().startsWith("El ZIP contiene"))) throw ex;
            throw new IOException("No se pudo inspeccionar el ZIP: " + ex.getMessage(), ex);
        }
        if (rootManifest) return null;
        if (manifests == 0) return null;
        if (manifests != 1 || prefix == null) {
            throw new IOException("El ZIP tiene más de un pack.ini; no se puede escoger una configuración de forma segura.");
        }

        File normalized = new File(root, ".gb-normalized-" + Long.toHexString(System.nanoTime()) + ".part");
        boolean complete = false;
        Set<String> writtenNames = new HashSet<>();
        long expanded = 0;
        long nextSpaceCheck = 0;
        int writtenEntries = 0;
        try (ZipInputStream input = new ZipInputStream(new java.io.BufferedInputStream(new java.io.FileInputStream(source)));
             ZipOutputStream output = new ZipOutputStream(new java.io.BufferedOutputStream(new FileOutputStream(normalized)))) {
            byte[] buffer = new byte[16384];
            ZipEntry entry;
            while ((entry = input.getNextEntry()) != null) {
                if (++writtenEntries > MAX_ARCHIVE_ENTRIES) throw new IOException("El ZIP contiene demasiadas entradas.");
                String original = safeEntryName(entry.getName(), entry.isDirectory());
                if (entry.isDirectory() && original.equals(prefix)) {
                    input.closeEntry();
                    continue;
                }
                // Move the pack's one wrapper folder to the ZIP root, but retain
                // unrelated README/license/artwork files elsewhere in the ZIP.
                // A collision after moving is rejected rather than silently dropping
                // either resource.
                String relative;
                if (original.startsWith(prefix)) relative = original.substring(prefix.length());
                else relative = original;
                if (relative.isEmpty()) {
                    input.closeEntry();
                    continue;
                }
                relative = safeEntryName(relative, entry.isDirectory());
                if (!writtenNames.add(relative.toLowerCase(Locale.ROOT))) throw new IOException("El ZIP contiene rutas duplicadas o ambiguas tras normalizar: " + relative);
                ZipEntry rewritten = new ZipEntry(relative);
                if (entry.getTime() >= 0) rewritten.setTime(entry.getTime());
                output.putNextEntry(rewritten);
                int read;
                long entryExpanded = 0;
                if (!entry.isDirectory()) {
                    while ((read = input.read(buffer)) != -1) {
                        if (Long.MAX_VALUE - entryExpanded < read || Long.MAX_VALUE - expanded < read) {
                            throw new IOException("El contenido descomprimido supera el rango admitido por el sistema de archivos.");
                        }
                        entryExpanded += read;
                        expanded += read;
                        if (expanded >= nextSpaceCheck) {
                            ensureAvailableSpace(root, read, "reorganizar todos los recursos del ZIP");
                            nextSpaceCheck = expanded + SPACE_CHECK_INTERVAL_BYTES;
                        }
                        output.write(buffer, 0, read);
                    }
                }
                output.closeEntry();
                input.closeEntry();
            }
            output.finish();
            output.flush();
            complete = true;
            return normalized;
        } finally {
            if (!complete) deleteIfPresent(normalized);
        }
    }

    private static String safeEntryName(String raw, boolean directory) throws IOException {
        if (raw == null || raw.isEmpty()) throw new IOException("Ruta insegura en el ZIP: nombre vacío.");
        String name = raw.replace('\\', '/');
        if (name.startsWith("/") || name.indexOf(':') >= 0 || name.indexOf('\0') >= 0) {
            throw new IOException("Ruta insegura en el ZIP: " + raw);
        }
        String check = directory && name.endsWith("/") ? name.substring(0, name.length() - 1) : name;
        if (check.isEmpty()) throw new IOException("Ruta insegura en el ZIP: " + raw);
        String[] parts = check.split("/", -1);
        for (String part : parts) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) {
                throw new IOException("Ruta insegura en el ZIP: " + raw);
            }
        }
        if (directory && !name.endsWith("/")) name += "/";
        return name;
    }

    private static void deleteIfPresent(File file) {
        if (file != null && file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }

    private static boolean isModelResource(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        return lower.endsWith(".obj") || lower.endsWith(".mtl") || lower.endsWith(".gltf") ||
               lower.endsWith(".glb") || lower.endsWith(".fbx") || lower.endsWith(".dae") ||
               lower.endsWith(".blend") || lower.endsWith(".smd") || lower.endsWith(".mdl") ||
               lower.endsWith(".mesh") || lower.endsWith(".model");
    }

    private static boolean isAudioResource(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        return lower.endsWith(".wav") || lower.endsWith(".ogg") || lower.endsWith(".mp3") ||
               lower.endsWith(".flac") || lower.endsWith(".opus") || lower.endsWith(".m4a") ||
               lower.endsWith(".aac");
    }

    private static boolean isRiceTextureName(String name) {
        if (name == null || !name.toLowerCase(Locale.ROOT).endsWith(".png")) return false;
        // Rice identity: <rom>#<crc>#<format>#<size>[_all|_rgb|_a].png,
        // with the optional palette segment accepted by the runtime parser.
        return name.matches("(?i).*#[0-9a-f]{8}#[0-9]+#[0-9]+(?:#[^#]+)?_(?:all|rgb|a)\\.png");
    }

    private static long queryDeclaredSize(ContentResolver resolver, Uri uri) {
        try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (index >= 0 && !cursor.isNull(index)) return cursor.getLong(index);
            }
        } catch (RuntimeException ignored) { /* Some providers don't publish size. */ }
        return -1L;
    }

    private static String queryDisplayName(ContentResolver resolver, Uri uri) {
        try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) return cursor.getString(index);
            }
        } catch (RuntimeException ignored) {
            // A provider may not expose DISPLAY_NAME; use the sanitized URI tail below.
        }
        String tail = uri.getLastPathSegment();
        return tail == null ? "GoldenBalloon-Pack.zip" : tail;
    }
}
