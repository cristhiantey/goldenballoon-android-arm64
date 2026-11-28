package android.util;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** Limited host stand-in: sufficient for the SaveDataManager transaction journal tests. */
public final class AtomicFile {
    private final File base;
    private final File backup;
    public AtomicFile(File base) { this.base = base; this.backup = new File(base.getPath() + ".bak"); }
    public FileOutputStream startWrite() throws IOException {
        if (base.exists() && !backup.exists()) Files.copy(base.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING);
        return new FileOutputStream(base, false);
    }
    public void finishWrite(FileOutputStream stream) throws IOException {
        stream.flush(); stream.getFD().sync(); stream.close(); backup.delete();
    }
    public void failWrite(FileOutputStream stream) {
        try { stream.close(); } catch (IOException ignored) {}
        if (backup.exists()) {
            try { Files.move(backup.toPath(), base.toPath(), StandardCopyOption.REPLACE_EXISTING); }
            catch (IOException ignored) {}
        } else base.delete();
    }
    public FileInputStream openRead() throws FileNotFoundException {
        if (backup.exists()) {
            try { Files.move(backup.toPath(), base.toPath(), StandardCopyOption.REPLACE_EXISTING); }
            catch (IOException ignored) {}
        }
        return new FileInputStream(base);
    }
    public void delete() { base.delete(); backup.delete(); }
}
