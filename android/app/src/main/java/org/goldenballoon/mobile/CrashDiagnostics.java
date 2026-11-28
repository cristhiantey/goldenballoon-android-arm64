package org.goldenballoon.mobile;

import android.app.ActivityManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Debug;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.AtomicFile;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.io.StringWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Small, opt-in-by-failure diagnostics for the native game process.
 * It never reads private system logs. Reports are created on the next launcher
 * start after an unclean game-process termination, not on clean exits.
 */
final class CrashDiagnostics {
    private static final String SESSION_FILE = "crash-session.json";
    private static final String EVENTS_FILE = "crash-events.log";
    private static final String REPORT_FILE = "crash-report-latest.txt";
    private static final String EXCEPTION_TRACE_FILE = "crash-exception-latest.txt";
    private static final long MAX_EVENTS_BYTES = 64L * 1024L;
    private static final Object LOCK = new Object();
    private static volatile boolean handlerInstalled;

    private CrashDiagnostics() {}

    static void begin(Context context, String stage, String gpuSummary) {
        Context c = context.getApplicationContext();
        synchronized (LOCK) {
            JSONObject session = new JSONObject();
            try {
                session.put("sessionId", UUID.randomUUID().toString());
                session.put("pid", android.os.Process.myPid());
                session.put("process", c.getPackageName() + ":game");
                session.put("startedAt", System.currentTimeMillis());
                session.put("clean", false);
                session.put("reported", false);
                session.put("stage", safe(stage, 180));
                session.put("gpu", safe(gpuSummary, 400));
                session.put("androidRelease", Build.VERSION.RELEASE);
                session.put("androidSdk", Build.VERSION.SDK_INT);
                session.put("model", Build.MANUFACTURER + " " + Build.MODEL);
                session.put("device", Build.DEVICE);
                session.put("hardware", Build.HARDWARE);
                session.put("abis", join(Build.SUPPORTED_ABIS));
                session.put("totalMemoryBytes", totalMemory(c));
                session.put("runtimeMaxHeapBytes", Runtime.getRuntime().maxMemory());
                session.put("packageName", c.getPackageName());
                session.put("is64Bit", Build.VERSION.SDK_INT >= 23 && android.os.Process.is64Bit());
                PackageInfo info = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
                session.put("versionName", info.versionName == null ? "desconocida" : info.versionName);
                session.put("versionCode", Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode);
            } catch (Exception ignored) {}
            // A report must contain this session's recent events, not stale rows
            // left by the session that already crashed and was reported.
            resetEvents(c);
            // New gameplay session supersedes any old crash artifact; the launcher
            // has already offered it to the user before this process is created.
            deleteQuietly(new File(c.getFilesDir(), REPORT_FILE));
            deleteQuietly(new File(c.getFilesDir(), "crash-native-trace.pb"));
            recordMemorySnapshot(c, session);
            writeJson(c, SESSION_FILE, session);
            appendEvent(c, session, "BEGIN", stage);
        }
        installExceptionHandler(c);
    }

    static void stage(Context context, String stage) {
        Context c = context.getApplicationContext();
        synchronized (LOCK) {
            JSONObject session = readJson(c, SESSION_FILE);
            if (session.length() == 0 || session.optInt("pid", -1) != android.os.Process.myPid()) return;
            try {
                session.put("stage", safe(stage, 180));
                session.put("updatedAt", System.currentTimeMillis());
                session.put("availableMemoryBytes", availableMemory(c));
                session.put("processPssKiB", Debug.getPss());
                recordMemorySnapshot(c, session);
            } catch (Exception ignored) {}
            writeJson(c, SESSION_FILE, session);
            appendEvent(c, session, "STAGE", stage);
        }
    }

    static void sample(Context context) {
        Context c = context.getApplicationContext();
        synchronized (LOCK) {
            JSONObject session = readJson(c, SESSION_FILE);
            if (session.length() == 0 || session.optInt("pid", -1) != android.os.Process.myPid() || session.optBoolean("clean", false)) return;
            try {
                session.put("availableMemoryBytes", availableMemory(c));
                session.put("processPssKiB", Debug.getPss());
                session.put("sampledAt", System.currentTimeMillis());
                recordMemorySnapshot(c, session);
            } catch (Exception ignored) {}
            writeJson(c, SESSION_FILE, session);
        }
    }

    static void finish(Context context, String reason) {
        Context c = context.getApplicationContext();
        synchronized (LOCK) {
            JSONObject session = readJson(c, SESSION_FILE);
            if (session.length() == 0 || session.optInt("pid", -1) != android.os.Process.myPid()) return;
            try {
                session.put("clean", true);
                session.put("finishedAt", System.currentTimeMillis());
                session.put("stage", safe(reason, 180));
            } catch (Exception ignored) {}
            writeJson(c, SESSION_FILE, session);
            appendEvent(c, session, "CLEAN_EXIT", reason);
        }
    }

    /** Called by the launcher, before starting a new game process. */
    static boolean inspectPrevious(Context context) {
        Context c = context.getApplicationContext();
        synchronized (LOCK) {
            JSONObject session = readJson(c, SESSION_FILE);
            if (session.length() == 0 || session.optBoolean("clean", false) || session.optBoolean("reported", false)) return false;
            int pid = session.optInt("pid", -1);
            if (pid <= 0 || processAlive(c, pid)) return false;
            String cause = session.optString("exception", "");
            collectPlatformExit(c, session, pid);
            if (cause.isEmpty()) cause = session.optString("platformExitCause", "");
            if (cause.isEmpty()) cause = "El proceso terminó sin salida normal. Android no publicó un motivo específico para este PID; la etapa y la memoria quedan como indicios, no como causa confirmada.";
            String description = session.optString("platformExitDescription", "");
            if (!description.isEmpty()) cause += "\nDetalle de Android: " + description;
            String report = createReport(c, session, cause);
            try {
                session.put("reported", true);
                session.put("reportCreatedAt", System.currentTimeMillis());
                session.put("reportFile", REPORT_FILE);
            } catch (Exception ignored) {}
            writeJson(c, SESSION_FILE, session);
            boolean downloaded = writeDownloads(c, report);
            android.util.Log.w("GoldenBalloon", "Se generó informe de cierre inesperado; causa exacta=" + !session.optString("exception").isEmpty() + ", Descargas=" + downloaded);
            return true;
        }
    }

    /** Store failures in a plain-text file under getFilesDir() for in-app export/diagnosis. */
    static void recordFailure(Context context, String stage, Throwable error) {
        if (context == null || error == null) return;
        Context c = context.getApplicationContext();
        String detail;
        try {
            StringWriter sw = new StringWriter(4096);
            PrintWriter pw = new PrintWriter(sw);
            pw.println("Stage: " + safe(stage, 180));
            pw.println("Time: " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT).format(new Date()));
            error.printStackTrace(pw); pw.flush();
            detail = sw.toString();
            if (detail.length() > 24000) detail = detail.substring(0, 24000) + "\n[truncated]\n";
        } catch (Throwable formattingFailure) {
            detail = error.getClass().getName() + ": " + safe(error.getMessage(), 500) + "\n(trace unavailable)";
        }
        try {
            File target = new File(c.getFilesDir(), EXCEPTION_TRACE_FILE);
            try (FileOutputStream out = new FileOutputStream(target, false)) {
                out.write(detail.getBytes(StandardCharsets.UTF_8)); out.flush(); out.getFD().sync();
            }
        } catch (Throwable writeFailure) { android.util.Log.e("GoldenBalloon", "Could not save failure trace", writeFailure); }
        try {
            synchronized (LOCK) {
                JSONObject session = readJson(c, SESSION_FILE);
                if (session.optInt("pid", -1) == android.os.Process.myPid()) {
                    session.put("stage", safe(stage, 180));
                    session.put("lastStoreError", error.getClass().getName() + ": " + safe(error.getMessage(), 800));
                    session.put("lastStoreErrorAt", System.currentTimeMillis());
                    writeJson(c, SESSION_FILE, session);
                    appendEvent(c, session, "STORE_FAILURE", error.getClass().getSimpleName() + ": " + safe(error.getMessage(), 500));
                }
            }
        } catch (Throwable ignored) {}
        android.util.Log.e("GoldenBalloon", safe(stage, 180), error);
    }

    private static void installExceptionHandler(final Context context) {
        if (handlerInstalled) return;
        synchronized (CrashDiagnostics.class) {
            if (handlerInstalled) return;
            final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
                try {
                    synchronized (LOCK) {
                        JSONObject session = readJson(context, SESSION_FILE);
                        if (session.optInt("pid", -1) == android.os.Process.myPid()) {
                            StringWriter sw = new StringWriter();
                            error.printStackTrace(new PrintWriter(sw));
                            String detail = sw.toString();
                            if (detail.length() > 12000) detail = detail.substring(0, 12000);
                            session.put("exception", error.getClass().getName() + ": " + safe(error.getMessage(), 800));
                            session.put("exceptionStack", detail);
                            try (FileOutputStream trace = new FileOutputStream(new File(context.getFilesDir(), EXCEPTION_TRACE_FILE), false)) {
                                trace.write(detail.getBytes(StandardCharsets.UTF_8)); trace.flush(); trace.getFD().sync();
                            } catch (Throwable ignoredTrace) {}
                            session.put("exceptionThread", thread == null ? "unknown" : safe(thread.getName(), 100));
                            session.put("stage", "Excepción Java no capturada");
                            session.put("clean", false);
                            writeJson(context, SESSION_FILE, session);
                            appendEvent(context, session, "UNCAUGHT", error.getClass().getSimpleName() + ": " + safe(error.getMessage(), 500));
                        }
                    }
                } catch (Throwable ignored) {}
                if (previous != null) previous.uncaughtException(thread, error);
                else android.os.Process.killProcess(android.os.Process.myPid());
            });
            handlerInstalled = true;
        }
    }

    private static String createReport(Context c, JSONObject s, String cause) {
        StringBuilder out = new StringBuilder(8192);
        out.append("Golden Balloon — informe de diagnóstico V4.8\n")
            .append("Generado: ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT).format(new Date())).append('\n')
            .append("Sesión: ").append(s.optString("sessionId", "desconocida")).append('\n')
            .append("Versión: ").append(s.optString("versionName", "desconocida")).append(" (versionCode ").append(s.optLong("versionCode", -1)).append(")\n")
            .append("Android: ").append(s.optString("androidRelease", Build.VERSION.RELEASE)).append(" / API ").append(s.optInt("androidSdk", Build.VERSION.SDK_INT)).append('\n')
            .append("Dispositivo: ").append(s.optString("model", Build.MANUFACTURER + " " + Build.MODEL)).append("; device=").append(s.optString("device", "n/d")).append("; hardware=").append(s.optString("hardware", "n/d")).append('\n')
            .append("ABI: ").append(s.optString("abis", join(Build.SUPPORTED_ABIS))).append("; proceso 64-bit: ").append(s.optBoolean("is64Bit")).append('\n')
            .append("Memoria física total: ").append(s.optLong("totalMemoryBytes", -1)).append(" bytes; heap máximo Java: ").append(s.optLong("runtimeMaxHeapBytes", -1)).append(" bytes\n")
            .append("Heap Java usado: ").append(s.optLong("runtimeHeapUsedBytes", -1)).append(" bytes; heap nativo asignado: ").append(s.optLong("nativeHeapAllocatedBytes", -1)).append(" bytes\n")
            .append("Salida reportada por Android: ").append(s.optString("platformExitReason", "no disponible")).append("; exitStatus=").append(s.optInt("platformExitStatus", -1)).append("; PSS/RSS al salir=").append(s.optLong("platformExitPssKiB", -1)).append("/").append(s.optLong("platformExitRssKiB", -1)).append(" KiB\n")
            .append("Descripción del sistema: ").append(s.optString("platformExitDescription", "no disponible")).append('\n')
            .append("Traza nativa disponible: ").append(s.optBoolean("nativeTraceSaved", false)).append('\n')
            .append("PID del juego: ").append(s.optInt("pid", -1)).append('\n')
            .append("Última etapa conocida: ").append(s.optString("stage", "desconocida")).append('\n')
            .append("Renderer/GPU comprobado: ").append(s.optString("gpu", "no disponible")).append('\n')
            .append("Memoria disponible en última muestra: ").append(s.has("availableMemoryBytes") ? s.optLong("availableMemoryBytes") + " bytes" : "no disponible").append('\n')
            .append("PSS del proceso en última muestra: ").append(s.has("processPssKiB") ? s.optLong("processPssKiB") + " KiB" : "no disponible").append('\n')
            .append("Motivo / límite de evidencia: ").append(cause).append("\n\n");
        String stack = s.optString("exceptionStack", "");
        if (!stack.isEmpty()) out.append("EXCEPCIÓN JAVA\n").append(stack).append("\n\n");
        out.append("EVENTOS RECIENTES (máx. 64 KiB)\n");
        File eventFile = new File(c.getFilesDir(), EVENTS_FILE);
        if (eventFile.isFile()) {
            try (FileInputStream in = new FileInputStream(eventFile); ByteArrayOutputStream b = new ByteArrayOutputStream()) {
                byte[] buf = new byte[4096]; int n;
                while ((n = in.read(buf)) != -1 && b.size() < MAX_EVENTS_BYTES) b.write(buf, 0, Math.min(n, (int)(MAX_EVENTS_BYTES - b.size())));
                out.append(b.toString("UTF-8"));
            } catch (Exception e) { out.append("No se pudo leer el registro de eventos: ").append(e.getClass().getSimpleName()).append('\n'); }
        } else out.append("Sin registro de eventos disponible.\n");
        out.append("\nNota: el motivo de ApplicationExitInfo es el dato que el sistema publica para el proceso; puede no estar disponible y no garantiza que se conserve un tombstone. El informe no lee el logcat privado. Si Android solo informa salida desconocida, la causa exacta queda sin confirmar.\n");
        String report = out.toString();
        try (FileOutputStream file = new FileOutputStream(new File(c.getFilesDir(), REPORT_FILE))) {
            file.write(report.getBytes(StandardCharsets.UTF_8)); file.getFD().sync();
        } catch (Exception e) { android.util.Log.e("GoldenBalloon", "No se pudo guardar informe", e); }
        return report;
    }

    static String reportPreview(Context context, int limit) {
        File file = new File(context.getFilesDir(), REPORT_FILE);
        if (!file.isFile()) return "El informe detallado ya no está disponible. Usa Compartir registros para exportar los eventos actuales.";
        try (FileInputStream in = new FileInputStream(file); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] b = new byte[2048]; int n;
            while ((n=in.read(b))!=-1 && out.size() < Math.max(512, limit)) out.write(b, 0, Math.min(n, Math.max(512, limit)-out.size()));
            String text = out.toString("UTF-8");
            if (file.length() > text.getBytes(StandardCharsets.UTF_8).length) text += "\n… (informe truncado en esta vista; el ZIP contiene el archivo completo)";
            return text;
        } catch (Exception ex) { return "No se pudo leer el informe: " + ex.getClass().getSimpleName(); }
    }

    private static void collectPlatformExit(Context c, JSONObject session, int pid) {
        if (Build.VERSION.SDK_INT < 30) return;
        try {
            ActivityManager am = (ActivityManager)c.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return;
            List<android.app.ApplicationExitInfo> history = am.getHistoricalProcessExitReasons(c.getPackageName(), pid, 12);
            if (history == null) return;
            long started = session.optLong("startedAt", 0L);
            android.app.ApplicationExitInfo match = null;
            for (android.app.ApplicationExitInfo exit : history) {
                if (exit == null) continue;
                boolean processMatches = (c.getPackageName() + ":game").equals(exit.getProcessName()) || c.getPackageName().equals(exit.getProcessName());
                if (!processMatches || (pid > 0 && exit.getPid() != pid) || exit.getTimestamp() < started - 5000L) continue;
                match = exit; break;
            }
            if (match == null) return;
            String reason = exitReasonName(match.getReason(), match.getStatus());
            session.put("platformExitReason", reason);
            session.put("platformExitCause", reason);
            session.put("platformExitReasonCode", match.getReason());
            session.put("platformExitStatus", match.getStatus());
            session.put("platformExitDescription", safe(match.getDescription(), 1200));
            session.put("platformExitProcessName", safe(match.getProcessName(), 180));
            session.put("platformExitTimestamp", match.getTimestamp());
            session.put("platformExitPssKiB", match.getPss());
            session.put("platformExitRssKiB", match.getRss());
            if (Build.VERSION.SDK_INT >= 31 && match.getReason() == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE) saveNativeTrace(c, match, session);
        } catch (Exception ex) { android.util.Log.w("GoldenBalloon", "ApplicationExitInfo no disponible", ex); }
    }

    private static String exitReasonName(int reason, int status) {
        switch (reason) {
            case android.app.ApplicationExitInfo.REASON_EXIT_SELF: return "La app finalizó su proceso (EXIT_SELF)";
            case android.app.ApplicationExitInfo.REASON_SIGNALED: return "Proceso terminado por señal (SIGNALED, status=" + status + ")";
            case android.app.ApplicationExitInfo.REASON_LOW_MEMORY: return "Android terminó el proceso por presión de memoria (LOW_MEMORY)";
            case android.app.ApplicationExitInfo.REASON_CRASH: return "Excepción/crash Java registrado por Android (CRASH)";
            case android.app.ApplicationExitInfo.REASON_CRASH_NATIVE: return "Crash nativo registrado por Android (CRASH_NATIVE)";
            case android.app.ApplicationExitInfo.REASON_ANR: return "La app no respondió (ANR)";
            case android.app.ApplicationExitInfo.REASON_INITIALIZATION_FAILURE: return "Fallo al inicializar el proceso";
            case android.app.ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE: return "Android terminó la app por uso excesivo de recursos";
            case android.app.ApplicationExitInfo.REASON_USER_REQUESTED: return "El usuario solicitó detener la app";
            case android.app.ApplicationExitInfo.REASON_USER_STOPPED: return "El usuario detuvo la app desde el sistema";
            case android.app.ApplicationExitInfo.REASON_DEPENDENCY_DIED: return "Murió un proceso del que dependía la app";
            default: return "Salida reportada por Android (reason=" + reason + ", status=" + status + ")";
        }
    }

    private static void saveNativeTrace(Context c, android.app.ApplicationExitInfo exit, JSONObject session) {
        File file = new File(c.getFilesDir(), "crash-native-trace.pb");
        try (InputStream in = exit.getTraceInputStream()) {
            if (in == null) return;
            try (FileOutputStream out = new FileOutputStream(file, false)) {
                byte[] buffer = new byte[8192]; int n; long total = 0;
                while ((n=in.read(buffer))!=-1 && total < 2L*1024*1024) {
                    int amount = (int)Math.min(n, 2L*1024*1024-total); out.write(buffer,0,amount); total += amount;
                    if (amount < n) break;
                }
                out.getFD().sync(); session.put("nativeTraceSaved", total > 0); session.put("nativeTraceBytes", total);
            }
        } catch (Exception ex) { android.util.Log.w("GoldenBalloon", "No se pudo guardar la traza nativa", ex); }
    }

    private static long totalMemory(Context c) {
        try { ActivityManager am=(ActivityManager)c.getSystemService(Context.ACTIVITY_SERVICE); ActivityManager.MemoryInfo i=new ActivityManager.MemoryInfo(); if(am!=null){am.getMemoryInfo(i);return i.totalMem;} }
        catch (RuntimeException ignored) {} return -1L;
    }
    private static void recordMemorySnapshot(Context c, JSONObject session) {
        try {
            session.put("availableMemoryBytes", availableMemory(c));
            session.put("processPssKiB", Debug.getPss());
            Runtime runtime=Runtime.getRuntime();
            session.put("runtimeHeapUsedBytes", runtime.totalMemory()-runtime.freeMemory());
            session.put("runtimeMaxHeapBytes", runtime.maxMemory());
            session.put("nativeHeapAllocatedBytes", Debug.getNativeHeapAllocatedSize());
            session.put("nativeHeapFreeBytes", Debug.getNativeHeapFreeSize());
        } catch (Exception ignored) {}
    }
    private static void deleteQuietly(File file) { try { if (file.isFile()) file.delete(); } catch (RuntimeException ignored) {} }

    private static boolean writeDownloads(Context c, String report) {
        if (Build.VERSION.SDK_INT < 29) return false;
        Uri uri = null;
        try {
            ContentValues values = new ContentValues();
            String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date());
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, "GoldenBalloon-crash-report-" + stamp + ".txt");
            values.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/GoldenBalloon");
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            uri = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) return false;
            try (OutputStream stream = c.getContentResolver().openOutputStream(uri, "w")) {
                if (stream == null) throw new java.io.IOException("No se abrió el destino de Descargas");
                stream.write(report.getBytes(StandardCharsets.UTF_8)); stream.flush();
            }
            ContentValues ready = new ContentValues(); ready.put(MediaStore.MediaColumns.IS_PENDING, 0);
            c.getContentResolver().update(uri, ready, null, null);
            return true;
        } catch (Exception e) {
            if (uri != null) try { c.getContentResolver().delete(uri, null, null); } catch (Exception ignored) {}
            android.util.Log.w("GoldenBalloon", "Descargas no disponible; informe queda en almacenamiento interno", e);
            return false;
        }
    }

    private static boolean processAlive(Context c, int pid) {
        try {
            ActivityManager am = (ActivityManager)c.getSystemService(Context.ACTIVITY_SERVICE);
            List<ActivityManager.RunningAppProcessInfo> processes = am == null ? null : am.getRunningAppProcesses();
            if (processes != null) {
                // A missing PID in a successfully returned process list is not
                // considered alive; /proc alone can mistake a recycled PID.
                String expectedProcess = c.getPackageName() + ":game";
                for (ActivityManager.RunningAppProcessInfo process : processes) {
                    if (process.pid == pid) return expectedProcess.equals(process.processName);
                }
                return false;
            }
        } catch (RuntimeException ignored) {}
        // If ActivityManager cannot provide a list, confirm that /proc still
        // belongs to this package before deferring the crash report.
        File cmdline = new File("/proc/" + pid + "/cmdline");
        if (!cmdline.isFile()) return false;
        try (FileInputStream in = new FileInputStream(cmdline); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[256]; int n;
            while ((n = in.read(buf)) != -1 && out.size() < 4096) out.write(buf, 0, Math.min(n, 4096 - out.size()));
            String processName = out.toString("UTF-8").replace('\u0000', ' ').trim();
            return processName.equals(c.getPackageName()) || processName.startsWith(c.getPackageName() + ":");
        } catch (Exception ignored) { return false; }
    }

    private static long availableMemory(Context c) {
        try {
            ActivityManager am = (ActivityManager)c.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo(); am.getMemoryInfo(info); return info.availMem;
        } catch (RuntimeException e) { return -1L; }
    }

    private static String join(String[] values) {
        if (values == null || values.length == 0) return "desconocida";
        StringBuilder b = new StringBuilder(); for (String v : values) { if (b.length() > 0) b.append(','); b.append(v); } return b.toString();
    }

    private static String safe(String text, int max) {
        if (text == null) return "";
        String value = text.replace('\n', ' ').replace('\r', ' ').replace('\u0000', ' ');
        return value.length() > max ? value.substring(0, max) : value;
    }

    private static void resetEvents(Context c) {
        File file = new File(c.getFilesDir(), EVENTS_FILE);
        try (FileOutputStream out = new FileOutputStream(file, false)) {
            out.write(new byte[0]); out.getFD().sync();
        } catch (Exception e) {
            android.util.Log.w("GoldenBalloon", "No se pudo iniciar el registro de diagnóstico", e);
        }
    }

    private static void appendEvent(Context c, JSONObject session, String type, String message) {
        File file = new File(c.getFilesDir(), EVENTS_FILE);
        String line = System.currentTimeMillis() + " session=" + session.optString("sessionId", "?") + " pid=" + session.optInt("pid", -1) + " " + type + " stage=" + safe(session.optString("stage", ""), 180) + " message=" + safe(message, 260) + "\n";
        try (FileOutputStream out = new FileOutputStream(file, true)) { out.write(line.getBytes(StandardCharsets.UTF_8)); }
        catch (Exception e) { android.util.Log.w("GoldenBalloon", "No se pudo registrar un evento de diagnóstico", e); }
        try {
            if (file.length() > MAX_EVENTS_BYTES) {
                byte[] tail;
                try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
                    int size = (int)Math.min(48L * 1024L, raf.length()); tail = new byte[size]; raf.seek(raf.length() - size); raf.readFully(tail);
                }
                int start = 0; while (start < tail.length && tail[start] != '\n') start++;
                int offset = Math.min(start + 1, tail.length);
                try (RandomAccessFile raf = new RandomAccessFile(file, "rw")) {
                    raf.seek(0); raf.write(tail, offset, tail.length - offset);
                    raf.setLength(tail.length - offset); raf.getFD().sync();
                }
            }
        } catch (Exception e) { android.util.Log.w("GoldenBalloon", "No se pudo limitar el registro de diagnóstico", e); }
    }

    private static JSONObject readJson(Context c, String name) {
        AtomicFile f = new AtomicFile(new File(c.getFilesDir(), name));
        try (FileInputStream in = f.openRead(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] b = new byte[2048]; int n; while ((n = in.read(b)) != -1 && out.size() < 32768) out.write(b, 0, Math.min(n, 32768 - out.size()));
            return new JSONObject(out.toString("UTF-8"));
        } catch (Exception e) { return new JSONObject(); }
    }

    private static void writeJson(Context c, String name, JSONObject json) {
        AtomicFile f = new AtomicFile(new File(c.getFilesDir(), name)); FileOutputStream out = null;
        try { out = f.startWrite(); out.write(json.toString().getBytes(StandardCharsets.UTF_8)); f.finishWrite(out); }
        catch (Exception e) { if (out != null) f.failWrite(out); android.util.Log.w("GoldenBalloon", "No se pudo persistir el estado de diagnóstico", e); }
    }
}
