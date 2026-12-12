package com.winlator;

import android.content.Context;

import com.winlator.core.TarCompressorUtils;
import com.winlator.xenvironment.RootFS;

import java.io.File;

/**
 * The rootfs has no locale files, so Wine cannot switch to a UTF-8 locale and reads the Unix file names as plain
 * ASCII. Every file with a Japanese / Korean name is then "not found" (Wolf RPG: Data/tatie/....png).
 *
 * The GitHub workflow builds ja_JP.utf8 and ko_KR.utf8 (same glibc 2.39 as the rootfs) into assets/locale.tzst.
 * They are unpacked once into rootfs/usr/lib/locale, and LOCPATH points glibc there.
 */
public final class WineLocale {
    private static final String ASSET = "locale.tzst";
    private static final String MARKER = ".anyplay-locale-v1";

    private WineLocale() {}

    /** Unpacks the locales (first launch only). Returns the folder for LOCPATH, or null when they are not available. */
    public static String install(Context context) {
        try {
            File dir = new File(RootFS.find(context).getRootDir(), "usr/lib/locale");
            File marker = new File(dir, MARKER);
            if (!marker.isFile()) {
                dir.mkdirs();
                if (!TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context, ASSET, dir)) return null;
                marker.createNewFile();
            }
            return new File(dir, "ja_JP.utf8/LC_CTYPE").isFile() ? dir.getPath() : null;
        }
        catch (Throwable t) {
            AnyPlayLog.write("Locale install failed: " + t);
            return null;
        }
    }
}
