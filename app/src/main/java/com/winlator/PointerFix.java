package com.winlator;

import android.content.Context;

import com.winlator.container.Container;
import com.winlator.core.EnvVars;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Unity 6 reads the mouse / touch only through WM_POINTER (EnableMouseInPointer). The Wine in this rootfs
 * only has a stub for it, so taps do nothing ("EnableMouseInPointer failed" in the Player.log).
 *
 * The fix is a small version.dll (source: tools/pointerfix, built by the GitHub workflow into
 * assets/pointerfix/version.dll). It is copied next to the game's exe and turns Wine's normal mouse
 * messages into the pointer messages Unity 6 waits for. Only Unity 6 games are touched.
 */
public final class PointerFix {
    private static final String ASSET = "pointerfix/version.dll";
    private static final String DLL_NAME = "version.dll";
    private static final String OVERRIDE = "version=n,b";
    /** A text that is inside our DLL: used so that a mod's own version.dll is never overwritten. */
    private static final String MARKER = "unity6_ptrfix.log";

    private PointerFix() {}

    /** Call before container.saveData(). Never throws. */
    public static void apply(Context context, Container container, File gameDir, String exeName) {
        boolean enabled = false;
        try {
            if (isUnity6(gameDir, exeName)) enabled = install(context, new File(gameDir, DLL_NAME));
        }
        catch (Exception e) {
            AnyPlayLog.write("Pointer fix failed: " + e);
        }

        // The container is shared by all games, so the settings are removed again for other games.
        EnvVars envVars = new EnvVars(container.getEnvVars());
        String overrides = envVars.get("WINEDLLOVERRIDES");
        overrides = overrides.replace(";" + OVERRIDE, "").replace(OVERRIDE + ";", "").replace(OVERRIDE, "");
        if (enabled) overrides = overrides.isEmpty() ? OVERRIDE : overrides + ";" + OVERRIDE;

        if (overrides.isEmpty()) envVars.remove("WINEDLLOVERRIDES");
        else envVars.put("WINEDLLOVERRIDES", overrides);

        // Debug: the DLL writes unity6_ptrfix.log into the game folder
        if (enabled && AnyPlayLog.ENABLED) envVars.put("UNITY6_PTRFIX_LOG", "1");
        else envVars.remove("UNITY6_PTRFIX_LOG");

        container.setEnvVars(envVars.toString());
        AnyPlayLog.write("Pointer fix (Unity 6): " + (enabled ? "on" : "off"));
    }

    private static boolean isUnity6(File gameDir, String exeName) throws IOException {
        if (!new File(gameDir, "UnityPlayer.dll").isFile()) return false;
        int dot = exeName.lastIndexOf('.');
        File dataDir = new File(gameDir, (dot > 0 ? exeName.substring(0, dot) : exeName) + "_Data");
        // The engine version (e.g. 6000.3.16f1) is written in the header of these files
        for (String name : new String[]{"globalgamemanagers", "data.unity3d"}) {
            File file = new File(dataDir, name);
            if (!file.isFile()) continue;
            byte[] header = new byte[256];
            try (InputStream in = new FileInputStream(file)) {
                int length = Math.max(0, in.read(header));
                if (new String(header, 0, length, StandardCharsets.ISO_8859_1).contains("6000.")) return true;
            }
        }
        return false;
    }

    private static boolean install(Context context, File target) throws IOException {
        byte[] dll;
        try (InputStream in = context.getAssets().open(ASSET)) {
            dll = readAll(in);
        }

        if (target.isFile()) {
            byte[] current;
            try (InputStream in = new FileInputStream(target)) {
                current = readAll(in);
            }
            if (!new String(current, StandardCharsets.ISO_8859_1).contains(MARKER)) {
                AnyPlayLog.write("Pointer fix: the game has its own version.dll, left untouched");
                return false;
            }
        }

        try (OutputStream out = new FileOutputStream(target, false)) {
            out.write(dll);
        }
        return true;
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[64 * 1024];
        int read;
        while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
        return out.toByteArray();
    }
}
