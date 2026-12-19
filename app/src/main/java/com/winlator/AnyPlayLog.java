package com.winlator;

import android.os.Environment;

import com.winlator.core.Callback;
import com.winlator.core.ProcessHelper;

import java.io.File;
import java.io.FileInputStream;
import java.util.Properties;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;

/**
 * Temporary debug log. Writes the plugin's own notes plus the Wine/Box64 output to
 *   /storage/emulated/0/AnyPlay/AnyPlayUnity/log.txt
 * (next to the AnyPlay app's own AnyPlay/Saves folder, so everything is in one place)
 * (the file is overwritten on every launch). Set ENABLED to false once games run fine.
 */
public final class AnyPlayLog {
    public static final boolean ENABLED = true;

    /** Set from launch.cfg (log_filter). null = keep every line. */
    public static volatile String lineFilter = null;

    private static final long MAX_BYTES = 20L * 1024 * 1024;
    private static PrintWriter writer;
    private static FileOutputStream stream;
    private static long written = 0;
    private static long startTime = 0;

    private static final Callback<String> PROCESS_OUTPUT = new Callback<String>() {
        @Override
        public void call(String line) {
            // launch.cfg log_filter=...: only Wine lines that contain the text (and errors) are kept, for very noisy debug channels
            String filter = lineFilter;
            if (filter != null && !filter.isEmpty() && line != null && !line.contains(filter) && !line.contains(":err:")) return;
            write(line);
        }
    };

    private AnyPlayLog() {}

    /** The plugin's folder for log.txt, launch.cfg and the game's own Player.log: /storage/emulated/0/AnyPlay/AnyPlayUnity */
    public static File dir() {
        return new File(Environment.getExternalStorageDirectory(), "AnyPlay/AnyPlayUnity");
    }

    /**
     * Optional test settings, read from /storage/emulated/0/AnyPlay/AnyPlayUnity/launch.cfg (one "key=value" per line,
     * use / instead of \\ in paths). Supported keys: game_args, dxvk_version, box64_preset, screen_size.
     * Only used while ENABLED is true.
     */
    public static Properties readConfig() {
        Properties props = new Properties();
        if (!ENABLED) return props;
        File file = new File(dir(), "launch.cfg");
        if (!file.isFile()) {
            // The old place (before the folder moved into AnyPlay/): still read, so an existing launch.cfg keeps working
            file = new File(Environment.getExternalStorageDirectory(), "Download/AnyPlayUnity/launch.cfg");
        }
        if (!file.isFile()) return props;
        try {
            FileInputStream in = new FileInputStream(file);
            try {
                props.load(in);
            } finally {
                in.close();
            }
        } catch (IOException ignored) {}
        return props;
    }

    /** Starts a fresh log file. Call before the game is launched. */
    public static synchronized void begin() {
        if (!ENABLED) return;
        close();
        try {
            File dir = dir();
            if (!dir.isDirectory() && !dir.mkdirs()) return;
            stream = new FileOutputStream(new File(dir, "log.txt"), false);
            writer = new PrintWriter(new OutputStreamWriter(stream, "UTF-8"), true);
            written = 0;
            startTime = System.currentTimeMillis();
        } catch (IOException e) {
            writer = null;
        }
    }

    /** Sends the Wine/Box64 output to the log file. Call after ProcessHelper.removeAllDebugCallbacks(). */
    public static void attachToProcessOutput() {
        if (!ENABLED) return;
        ProcessHelper.addDebugCallback(PROCESS_OUTPUT);
    }

    public static synchronized void write(String line) {
        if (writer == null || line == null) return;
        written += line.length() + 1;
        if (written > MAX_BYTES) return;
        // Seconds since the launch, so slow loading phases show up in the log
        writer.println(String.format(java.util.Locale.US, "[%7.1fs] ", (System.currentTimeMillis() - startTime) / 1000.0) + line);
    }

    /** Forces the log onto the storage, so the last lines are not lost when the phone switches off suddenly. */
    public static synchronized void sync() {
        try {
            if (writer != null && stream != null) {
                writer.flush();
                stream.getFD().sync();
            }
        } catch (Exception ignored) {}
    }

    private static void close() {
        if (writer != null) {
            writer.close();
            writer = null;
            stream = null;
        }
    }
}
