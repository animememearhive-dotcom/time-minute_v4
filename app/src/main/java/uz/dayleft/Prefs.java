package uz.dayleft;

import android.content.Context;
import android.content.SharedPreferences;

final class Prefs {
    static final String FILE = "dayleft";
    static final String KEY_MODE = "mode";     // "video" | "rings"
    static final String KEY_SOURCE = "source"; // "builtin" | "custom"
    static final String KEY_URI = "uri";
    static final String KEY_MUTE = "mute";
    static final String KEY_UNIT = "unit";
    static final String KEY_SCOPE = "scope";
    static final String KEY_ERROR = "last_error"; // last video error, written by the wallpaper service

    static final String MODE_VIDEO = "video";
    static final String MODE_RINGS = "rings";
    static final String SRC_BUILTIN = "builtin";
    static final String SRC_CUSTOM = "custom";

    private Prefs() {}

    static SharedPreferences get(Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
