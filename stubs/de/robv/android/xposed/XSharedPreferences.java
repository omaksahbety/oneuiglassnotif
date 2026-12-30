package de.robv.android.xposed;
public final class XSharedPreferences {
    public XSharedPreferences(String pkg, String file) {}
    public void reload() {}
    public boolean getBoolean(String k, boolean d) { return d; }
    public String getString(String k, String d) { return d; }
    public int getInt(String k, int d) { return d; }
}
