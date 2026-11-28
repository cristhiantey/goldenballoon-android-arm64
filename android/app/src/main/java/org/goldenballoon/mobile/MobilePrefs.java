package org.goldenballoon.mobile;
import android.content.Context;
import android.util.AtomicFile;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
/** Reloaded across the isolated game process; never overwrites engine video.ini. */
final class MobilePrefs {
    final JSONObject data;
    private final AtomicFile file;
    private final AtomicFile backup;
    private final File directory;
    private boolean recovered;
    MobilePrefs(Context context) {
        directory = context.getFilesDir();
        file = new AtomicFile(new File(directory, "mobile-settings.json"));
        backup = new AtomicFile(new File(directory, "mobile-settings-backup.json"));
        JSONObject loaded = readObject(file);
        if (loaded == null) {
            preserveCorruptPrimary();
            loaded = readObject(backup);
            if (loaded != null) {
                recovered = true;
                android.util.Log.w("GoldenBalloon", "Ajustes recuperados desde la copia de seguridad.");
                // Restore the repaired primary immediately so subsequent launches
                // do not depend on the backup being read every time.
                try { writeAtomic(file, loaded.toString().getBytes(StandardCharsets.UTF_8)); }
                catch (IOException ex) { android.util.Log.w("GoldenBalloon", "Los ajustes se recuperaron en memoria, pero el fichero principal sigue sin poder repararse.", ex); }
            }
        }
        if (loaded == null) loaded = new JSONObject();
        data = loaded;
    }
    boolean wasRecovered() { return recovered; }
    boolean flag(String key, boolean fallback) { return data.optBoolean(key, fallback); }
    int number(String key, int fallback) { return data.optInt(key, fallback); }
    void put(String key, Object value) { try { data.put(key, value); } catch (Exception ex) { throw new IllegalArgumentException(ex); } }
    void save() throws IOException {
        byte[] bytes = data.toString().getBytes(StandardCharsets.UTF_8);
        writeAtomic(file, bytes);
        try { writeAtomic(backup, bytes); }
        catch (IOException ex) { android.util.Log.w("GoldenBalloon", "No se pudo renovar la copia de seguridad de los ajustes.", ex); }
        recovered = false;
    }
    private static JSONObject readObject(AtomicFile source) {
        try (FileInputStream in = source.openRead(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096]; int count;
            while ((count = in.read(buffer)) != -1) {
                if (bytes.size() + count > 1024 * 1024) return null;
                bytes.write(buffer, 0, count);
            }
            return new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
        } catch (Exception ex) { return null; }
    }
    private static void writeAtomic(AtomicFile target, byte[] bytes) throws IOException {
        FileOutputStream out = null;
        try { out = target.startWrite(); out.write(bytes); out.getFD().sync(); target.finishWrite(out); }
        catch (IOException ex) { if (out != null) target.failWrite(out); throw ex; }
    }
    private void preserveCorruptPrimary() {
        File primary = new File(directory, "mobile-settings.json");
        if (!primary.isFile() || primary.length() == 0) return;
        File saved = new File(directory, "mobile-settings-corrupt-" +
            new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date()) + ".json");
        try (FileInputStream in = new FileInputStream(primary); FileOutputStream out = new FileOutputStream(saved)) {
            byte[] b = new byte[4096]; int n; while ((n=in.read(b))!=-1) out.write(b,0,n); out.getFD().sync();
        } catch (IOException ex) { android.util.Log.w("GoldenBalloon", "No se pudo conservar el JSON de ajustes dañado.", ex); }
    }
}
