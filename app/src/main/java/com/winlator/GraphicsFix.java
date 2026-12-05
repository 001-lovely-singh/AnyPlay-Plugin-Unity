package com.winlator;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Remembers, per game, that it needs cnc-ddraw instead of Wine's own DirectDraw.
 *
 * Wine's ddraw (WineD3D) needs OpenGL, and this rootfs has no libEGL.so.1, so a game that goes that way closes
 * right after start. XServerDisplayActivity notices the error, sets the flag here and restarts the game once;
 * from then on LaunchActivity starts that game with cnc-ddraw. Games that already work are never touched.
 */
public final class GraphicsFix {
    private static final String PREFS = "anyplay_graphics_fix";

    private GraphicsFix() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean needsCncDdraw(Context context, String gameKey) {
        return gameKey != null && prefs(context).getBoolean("cnc_ddraw:" + gameKey, false);
    }

    public static void markCncDdraw(Context context, String gameKey) {
        if (gameKey == null) return;
        // commit(), not apply(): the process may be killed right after this
        prefs(context).edit().putBoolean("cnc_ddraw:" + gameKey, true).commit();
    }
}
