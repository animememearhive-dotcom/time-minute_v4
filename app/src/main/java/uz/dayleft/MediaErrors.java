package uz.dayleft;

import android.media.MediaPlayer;

/** Turns MediaPlayer / IO failures into readable messages. */
final class MediaErrors {
    private MediaErrors() {}

    static String describe(int what, int extra) {
        String w;
        switch (what) {
            case MediaPlayer.MEDIA_ERROR_SERVER_DIED: w = "процесс медиасервера завершился"; break;
            case MediaPlayer.MEDIA_ERROR_UNKNOWN: w = "неизвестная ошибка"; break;
            default: w = "ошибка " + what;
        }
        String e;
        switch (extra) {
            case MediaPlayer.MEDIA_ERROR_IO: e = "ошибка чтения файла (нет доступа?)"; break;
            case MediaPlayer.MEDIA_ERROR_MALFORMED: e = "повреждённый файл/контейнер"; break;
            case MediaPlayer.MEDIA_ERROR_UNSUPPORTED: e = "формат или кодек не поддерживается"; break;
            case MediaPlayer.MEDIA_ERROR_TIMED_OUT: e = "тайм-аут"; break;
            case -38: e = "плеер в неверном состоянии"; break;
            default: e = "код " + extra;
        }
        return w + " (" + e + ")";
    }

    static String describe(Throwable t) {
        String m = t.getMessage();
        String type = t.getClass().getSimpleName();
        if (t instanceof SecurityException) {
            return "нет прав на файл (" + type + (m != null ? ": " + m : "") + ")";
        }
        if (t instanceof java.io.FileNotFoundException) {
            return "файл не найден или недоступен (" + (m != null ? m : type) + ")";
        }
        return type + (m != null ? ": " + m : "");
    }
}
