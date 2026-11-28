package android.os;
public class HandlerThread {
    public HandlerThread(String name, int priority) {}
    public void start() {}
    public Looper getLooper() { return new Looper(); }
    public boolean quitSafely() { return true; }
}
