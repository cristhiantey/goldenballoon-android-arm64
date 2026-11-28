package android.content;

import java.io.File;

/** Minimal host-only stand-in used to exercise file logic without an Android SDK. */
public class Context {
    private final File filesDir;
    public Context(File filesDir) { this.filesDir = filesDir; }
    public Context getApplicationContext() { return this; }
    public File getFilesDir() { return filesDir; }
}
