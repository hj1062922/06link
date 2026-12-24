package dev.link06.carcontrol;

import android.util.Log;

final class DebugLog {
    private DebugLog() {
    }

    static void w(String tag, String message) {
        if (BuildConfig.DEBUG && !message.startsWith("响应")) {
            Log.d("Link06/" + tag, message);
        }
    }
}
