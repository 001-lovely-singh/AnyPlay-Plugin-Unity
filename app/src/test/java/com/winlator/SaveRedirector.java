package com.winlator;

import android.os.Environment;

import com.winlator.container.Container;
import com.winlator.core.FileUtils;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * Keeps the saves of a game in the same public place as the main AnyPlay app:
 *
 *     /storage/emulated/0/AnyPlay/Saves/<zip file name, or game folder name>/
 *
 * Android cannot create a symlink INSIDE shared storage, but a symlink in the plugin's own
 * storage that points TO shared storage works (same as the G: drive). So:
 *
 *  - Unity (zip or folder): the Wine user folders (AppData\LocalLow / Roaming / Local, Documents) of the
 *    container are linked to AnyPlay/Saves/<name>/AppData/... and /Documents.
 *    Not covered: PlayerPrefs, which Unity keeps in the Wine registry (inside the container).
 *  - Wolf RPG from a ZIP: the game's "Save" / "SaveData" folder (inside the unpacked cache) is linked to
 *    AnyPlay/Saves/<name>/Save and /SaveData.
 *  - Wolf RPG from an extracted FOLDER: nothing is linked. The game folder is on shared storage already, so
 *    its Save / SaveData folder simply stays there.
 *
 * Every launch re-points the links to the game that is starting, so games never share saves.
 */
public final class SaveRedirector {
    private static final String SAVES_PATH = "AnyPlay/Saves";
    private static final String[] WOLF_NAMES = {"Save", "SaveData"};
    /** Wine user folder (relative to users/xuser) -> folder inside AnyPlay/Saves/<name>/ */
    private static final String[][] UNITY_LINKS = {
        {"AppData/LocalLow", "AppData/LocalLow"},
        {"AppData/Roaming", "AppData/Roaming"},
        {"AppData/Local", "AppData/Local"},
        {"Documents", "Documents"},
    };

    private SaveRedirector() {}

    /**
     * Call right before the game starts (after the game's folder / unpacked cache is ready).
     * [gameDir] = folder of the game exe (mounted as G:). Never throws.
     */
    public static void apply(Container container, File gameDir, String gameZip, String gameDirExtra) {
        try {
            boolean fromZip = gameZip != null && !gameZip.isEmpty();
            boolean wolf = UnityZipExtractor.isWolfGameDir(gameDir);
            String name = nameFor(gameZip, gameDirExtra, gameDir);
            File saveRoot = prepareSaveRoot(name);
            File userDir = container.getUserDir();

            if (wolf) {
                // A Wolf game must not write into the AppData of a Unity game played before it.
                for (String[] pair : UNITY_LINKS) unlink(new File(userDir, pair[0]));

                if (fromZip) {
                    if (saveRoot != null) linkWolfSaves(gameDir, saveRoot);
                    else unlinkWolfSaves(gameDir);
                    AnyPlayLog.write("Saves (Wolf, zip): " + (saveRoot != null ? saveRoot.getPath() : "shared folder unavailable, kept in the game cache"));
                }
                else AnyPlayLog.write("Saves (Wolf, folder): stay in the game folder " + gameDir.getPath());
            }
            else {
                if (saveRoot != null) {
                    for (String[] pair : UNITY_LINKS) link(new File(userDir, pair[0]), new File(saveRoot, pair[1]), false);
                    // Older Wine versions call the documents folder "My Documents"
                    File myDocs = new File(userDir, "My Documents");
                    if (myDocs.exists() || FileUtils.isSymlink(myDocs)) link(myDocs, new File(saveRoot, "Documents"), false);
                }
                else {
                    for (String[] pair : UNITY_LINKS) unlink(new File(userDir, pair[0]));
                    unlink(new File(userDir, "My Documents"));
                }
                AnyPlayLog.write("Saves (Unity): " + (saveRoot != null ? saveRoot.getPath() : "shared folder unavailable, kept in the container"));
            }
        }
        catch (Exception e) {
            AnyPlayLog.write("Save redirect failed: " + e);
        }
    }

    // ------------------------------------------------------------------------------------------

    /** Same naming as the main app: the zip's file name without extension, or the game folder's name. */
    static String nameFor(String gameZip, String gameDirExtra, File gameDir) {
        String raw;
        if (gameZip != null && !gameZip.isEmpty()) {
            raw = new File(gameZip).getName();
            int dot = raw.lastIndexOf('.');
            if (dot > 0) raw = raw.substring(0, dot);
        }
        else if (gameDirExtra != null && !gameDirExtra.isEmpty()) raw = new File(gameDirExtra).getName();
        else raw = gameDir.getName();

        String name = raw.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        while (name.startsWith(".")) name = name.substring(1);
        while (name.endsWith(".")) name = name.substring(0, name.length() - 1);
        name = name.trim();
        return name.isEmpty() ? "Game" : name;
    }

    /** /storage/emulated/0/AnyPlay/Saves/<name>, or null if it can't be created / written. */
    private static File prepareSaveRoot(String name) {
        File dir = new File(Environment.getExternalStorageDirectory(), SAVES_PATH + "/" + name);
        if ((dir.isDirectory() || dir.mkdirs()) && dir.canWrite()) return dir;
        return null;
    }

    // ---- Wolf RPG (zip): Save / SaveData inside the unpacked cache ---------------------------------

    private static void linkWolfSaves(File gameDir, File saveRoot) {
        boolean anyExists = false;
        for (String n : WOLF_NAMES) if (findIgnoreCase(gameDir, n) != null) anyExists = true;

        for (String n : WOLF_NAMES) {
            File existing = findIgnoreCase(gameDir, n);
            // The zip already has one of them: use only that one. It has neither: link both (we can't know which one the game uses).
            if (existing == null && anyExists) continue;
            File linkFile = existing != null ? existing : new File(gameDir, n);
            link(linkFile, new File(saveRoot, n), true);
        }
    }

    private static void unlinkWolfSaves(File gameDir) {
        for (String n : WOLF_NAMES) {
            File existing = findIgnoreCase(gameDir, n);
            if (existing != null) unlink(existing);
        }
    }

    private static File findIgnoreCase(File dir, String name) {
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) if (f.getName().equalsIgnoreCase(name)) return f;
        return null;
    }

    // ---- link helpers ------------------------------------------------------------------------------

    /**
     * Makes [linkFile] a symlink to [target]. A real folder that is in the way is either moved into [target]
     * ([moveOldInto] and [target] is empty) or renamed to "<name>.anyplay_orig", so nothing is lost.
     */
    private static void link(File linkFile, File target, boolean moveOldInto) {
        target.mkdirs();
        File parent = linkFile.getParentFile();
        if (parent != null) parent.mkdirs();

        if (FileUtils.isSymlink(linkFile)) linkFile.delete(); // removes only the link, never the target's content
        else if (linkFile.exists()) {
            boolean moved = false;
            if (moveOldInto && linkFile.isDirectory() && isEmpty(target)) {
                try {
                    copyTree(linkFile, target);
                    deleteTree(linkFile);
                    moved = true;
                }
                catch (IOException e) {
                    AnyPlayLog.write("Could not move old saves " + linkFile + ": " + e);
                }
            }
            if (!moved && linkFile.exists()) {
                File orig = new File(linkFile.getPath() + ".anyplay_orig");
                if (orig.exists()) orig = new File(linkFile.getPath() + ".anyplay_orig" + System.currentTimeMillis());
                if (!linkFile.renameTo(orig)) {
                    AnyPlayLog.write("Could not move " + linkFile + " out of the way, saves not redirected");
                    return;
                }
            }
        }

        FileUtils.symlink(target, linkFile);
        if (!FileUtils.isSymlink(linkFile)) AnyPlayLog.write("Could not create the link " + linkFile + " -> " + target);
    }

    /** Turns a link made by [link] back into a normal empty folder. */
    private static void unlink(File linkFile) {
        if (FileUtils.isSymlink(linkFile)) {
            linkFile.delete();
            linkFile.mkdirs();
        }
    }

    private static boolean isEmpty(File dir) {
        String[] names = dir.list();
        return names == null || names.length == 0;
    }

    private static void copyTree(File src, File dst) throws IOException {
        if (FileUtils.isSymlink(src)) return;
        if (src.isDirectory()) {
            dst.mkdirs();
            File[] kids = src.listFiles();
            if (kids != null) for (File k : kids) copyTree(k, new File(dst, k.getName()));
        }
        else Files.copy(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    private static void deleteTree(File f) {
        if (!FileUtils.isSymlink(f)) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteTree(k);
        }
        f.delete();
    }
}
