package com.winlator;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Remembers, per game, that it must run Wine's DirectDraw (WineD3D) with the GDI renderer instead of OpenGL.
 *
 * WineD3D normally needs OpenGL, and this rootfs has no libEGL.so.1, so a game that goes that way closes
 * right after start. XServerDisplayActivity notices the error, sets the flag here and restarts the game once;
 * from then on LaunchActivity starts that game with WINE_D3D_CONFIG=renderer=gdi. Games that already work are never touched.
 * (cnc-ddraw is no replacement: some games create DirectDraw through COM, which cnc-ddraw can't do.)
 */
public final class GraphicsFix {
    private static final String PREFS = "anyplay_graphics_fix";

    private GraphicsFix() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean needsGdiRenderer(Context context, String gameKey) {
        return gameKey != null && prefs(context).getBoolean("gdi_renderer:" + gameKey, false);
    }

    public static void markGdiRenderer(Context context, String gameKey) {
        if (gameKey == null) return;
        // commit(), not apply(): the process may be killed right after this
        prefs(context).edit().putBoolean("gdi_renderer:" + gameKey, true).commit();
    }
}
