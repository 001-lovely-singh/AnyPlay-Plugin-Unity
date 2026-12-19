package com.winlator;

import android.Manifest;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.util.Log;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.container.GraphicsDrivers;
import com.winlator.core.AppUtils;
import com.winlator.core.EnvVars;
import com.winlator.xenvironment.RootFSInstaller;

import org.json.JSONObject;

import java.io.File;
import java.util.Properties;

/**
 * Entry point used by Any Play. Shows only a loading screen, then starts the game directly.
 *
 * Intent action: com.anyplay.unityplugin.action.RUN_GAME
 * Extras (one of the first three is required):
 *   game_dir     (String) folder that contains the .exe and <name>_Data. The plugin finds the exe itself.
 *   game_zip     (String) a .zip of the game. The plugin unpacks it once into its own storage (cached), then plays it.
 *   game_path    (String) full path of the .exe, if already known
 *   game_title   (String, optional)
 *   game_args    (String, optional) Unity launch flags
 *   screen_size  (String, optional) default "1280x720"
 *   box64_preset (String, optional) default "STABILITY"
 */
public class LaunchActivity extends AppCompatActivity {
    public static final String ACTION_LAUNCH = "com.anyplay.unityplugin.action.RUN_GAME";
    private static final String TAG = "AnyPlayUnity";
    private static final String CONTAINER_NAME = "AnyPlayUnity";
    private static final String DEFAULT_SCREEN_SIZE = "1280x720";
    private static final String DEFAULT_BOX64_PRESET = "STABILITY";
    private static final int PERMISSION_REQUEST_CODE = 100;

    private String gamePath;
    private String gameZip;
    private String gameDirExtra;
    private String gameArgs;
    private String screenSize;
    private String box64Preset;
    private TextView statusView;
    private boolean started = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppUtils.hideSystemUI(this);
        AppUtils.keepScreenOn(this);
        buildLoadingUI();

        Intent intent = getIntent();
        gamePath = intent.getStringExtra("game_path");
        gameZip = intent.getStringExtra("game_zip");
        gameDirExtra = intent.getStringExtra("game_dir");
        gameArgs = intent.getStringExtra("game_args");
        screenSize = intent.getStringExtra("screen_size");
        box64Preset = intent.getStringExtra("box64_preset");

        if (gameZip != null && gameZip.isEmpty()) gameZip = null;
        if (screenSize == null || !screenSize.matches("\\d{3,4}x\\d{3,4}")) screenSize = DEFAULT_SCREEN_SIZE;
        if (box64Preset == null || box64Preset.isEmpty()) box64Preset = DEFAULT_BOX64_PRESET;
        if (gameArgs == null) gameArgs = "";

        if (!hasStoragePermission()) {
            ActivityCompat.requestPermissions(this,
                new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE},
                PERMISSION_REQUEST_CODE);
        }
        else prepare();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) prepare();
            else {
                Toast.makeText(this, "Storage permission is required to open the game.", Toast.LENGTH_LONG).show();
                finish();
            }
        }
    }

    private boolean hasStoragePermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
               ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    /** Checked only after the storage permission is granted (isFile() is always false without it). */
    private boolean gameFilesOk() {
        if (gameZip == null && (gamePath == null || gamePath.isEmpty()) && gameDirExtra != null) {
            File exe = UnityZipExtractor.locateExe(new File(gameDirExtra));
            if (exe != null) gamePath = exe.getPath();
        }
        boolean zipOk = gameZip != null && (new File(gameZip)).isFile();
        boolean exeOk = gamePath != null && (new File(gamePath)).isFile();
        if (!zipOk && !exeOk) {
            Log.e(TAG, "Game file not found. zip=" + gameZip + " exe=" + gamePath + " dir=" + gameDirExtra);
            Toast.makeText(this, "Game file not found. It may have been moved or deleted.", Toast.LENGTH_LONG).show();
            return false;
        }
        return true;
    }

    private String dxvkVersion = "";
    private String ddrawWrapper = "";
    /** Debug only (launch.cfg env_vars=KEY=VALUE KEY2=VALUE): extra Wine environment variables for testing. */
    private String testEnv = "";
    /** Debug only (launch.cfg no_locale=1): do not use the locale files, to compare start-up times. */
    private boolean noLocale = false;
    /** Debug only (launch.cfg memory_cap_mb=N): -1 = automatic (default), 0 = no limit, N = fixed limit in MB. */
    private int memoryCapMb = -1;


    /**
     * Games open in a window with a Windows title bar. The plugin presses the game's own full screen key once
     * (F4 for Wolf RPG, Alt+Enter for everything else, e.g. Unity) to switch to full screen.
     */
    private boolean autoFullscreen = true;

    /** All games: make the Windows title bar and border of the game window as thin as possible. */
    private boolean thinWindowFrame = true;

    /** Debug only: values from AnyPlay/AnyPlayUnity/launch.cfg win over the defaults. Also asks Unity for its own log file. */
    private void applyTestConfig() {
        if (!AnyPlayLog.ENABLED) return;
        Properties cfg = AnyPlayLog.readConfig();
        if (cfg.getProperty("game_args") != null) gameArgs = cfg.getProperty("game_args").trim();
        if (cfg.getProperty("screen_size") != null && cfg.getProperty("screen_size").trim().matches("\\d{3,4}x\\d{3,4}")) screenSize = cfg.getProperty("screen_size").trim();
        if (cfg.getProperty("box64_preset") != null && !cfg.getProperty("box64_preset").trim().isEmpty()) box64Preset = cfg.getProperty("box64_preset").trim();
        if (cfg.getProperty("dxvk_version") != null) dxvkVersion = cfg.getProperty("dxvk_version").trim();
        if (cfg.getProperty("ddraw_wrapper") != null) ddrawWrapper = cfg.getProperty("ddraw_wrapper").trim();
        if (cfg.getProperty("memory_cap_mb") != null && cfg.getProperty("memory_cap_mb").trim().matches("\\d{1,5}")) memoryCapMb = Integer.parseInt(cfg.getProperty("memory_cap_mb").trim());
        // launch.cfg: auto_fullscreen=0 (or the old auto_f4=0) turns the automatic full screen key off
        if ("0".equals(cfg.getProperty("auto_fullscreen", "").trim()) || "0".equals(cfg.getProperty("auto_f4", "").trim())) autoFullscreen = false;
        // launch.cfg: thin_frame=0 keeps the normal Windows title bar / border
        if ("0".equals(cfg.getProperty("thin_frame", "").trim())) thinWindowFrame = false;
        // launch.cfg: env_vars=WINEDEBUG=+file   and   log_filter=tatie  (only Wine lines with that text are logged)
        if (cfg.getProperty("env_vars") != null) testEnv = cfg.getProperty("env_vars").trim();
        noLocale = "1".equals(cfg.getProperty("no_locale") != null ? cfg.getProperty("no_locale").trim() : "");
        AnyPlayLog.lineFilter = cfg.getProperty("log_filter") != null ? cfg.getProperty("log_filter").trim() : null;
        // Unity writes its own log into the game folder (G: is the game folder)
        if (!gameArgs.contains("-logFile")) gameArgs = (gameArgs + " -logFile F:/AnyPlay-Player.log").trim();
        AnyPlayLog.write("test config: args=" + gameArgs + " screen=" + screenSize + " box64=" + box64Preset + " dxvk=" + (dxvkVersion.isEmpty() ? "default" : dxvkVersion) + " ddraw=" + (ddrawWrapper.isEmpty() ? "default" : ddrawWrapper));
    }

    private void prepare() {
        if (started) return;
        started = true;

        if (!gameFilesOk()) {
            finish();
            return;
        }

        AnyPlayLog.begin();
        AnyPlayLog.write("AnyPlay Unity Plugin launch");
        applyTestConfig();
        AnyPlayLog.write("zip=" + gameZip + " exe=" + gamePath + " dir=" + gameDirExtra);

        if (RootFSInstaller.isInstallNeeded(this)) {
            setStatus("Setting up for the first time...");
            RootFSInstaller.install(this, this::resolveGame);
        }
        else resolveGame();
    }

    /** For a zip: unpack it into the cache first (background thread), then create the container and launch. */
    private void resolveGame() {
        if (gameZip == null) {
            prepareContainer();
            return;
        }
        setStatus("Preparing the game (unpacking the zip, first launch only)...");
        final File zip = new File(gameZip);
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    File root = UnityZipExtractor.prepare(LaunchActivity.this, zip, new UnityZipExtractor.Progress() {
                        @Override
                        public void onPercent(final int percent) {
                            runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    setStatus("Unpacking game... " + percent + "%");
                                }
                            });
                        }
                    });
                    final File exe = UnityZipExtractor.locateExe(root);
                    if (exe == null) throw new java.io.IOException("No Unity game (.exe) found inside the zip.");
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            gamePath = exe.getPath();
                            prepareContainer();
                        }
                    });
                }
                catch (final Exception e) {
                    Log.e(TAG, "Zip unpack failed: " + zip, e);
                    AnyPlayLog.write("Zip unpack failed: " + e);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(LaunchActivity.this, "Couldn't unpack the zip: " + e.getMessage(), Toast.LENGTH_LONG).show();
                            finish();
                        }
                    });
                }
            }
        }).start();
    }

    private void prepareContainer() {
        setStatus("Getting the game ready...");
        final ContainerManager manager = new ContainerManager(this);

        Container container = null;
        for (Container item : manager.getContainers()) {
            if (CONTAINER_NAME.equals(item.getName())) {
                container = item;
                break;
            }
        }

        if (container != null) {
            launchGame(container);
            return;
        }

        try {
            JSONObject data = new JSONObject();
            data.put("name", CONTAINER_NAME);
            data.put("screenSize", screenSize);
            data.put("box64Preset", box64Preset);
            // The Winlator UI sets this for new containers; creating one from JSON without it falls back to Vortek.
            data.put("graphicsDriver", GraphicsDrivers.getDefaultDriver(this));
            manager.createContainerAsync(data, this::launchGame);
        }
        catch (Exception e) {
            Log.e(TAG, "Container creation failed", e);
            Toast.makeText(this, "Couldn't create the game container.", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    /**
     * How much video memory (MB) the game may see. Based on the phone's RAM, and lower when many other apps are open.
     * Returns 0 for "no limit".
     */
    private int getMemoryCapMb() {
        if (memoryCapMb >= 0) return memoryCapMb;
        try {
            ActivityManager am = (ActivityManager)getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(info);
            long totalMb = info.totalMem / (1024 * 1024);
            long availMb = info.availMem / (1024 * 1024);
            // Android reports a bit less than the printed size (an 8 GB phone shows about 7.4 GB)
            int cap = totalMb < 4500 ? 768 : totalMb < 6500 ? 1536 : totalMb < 9000 ? 2048 : 3072;
            long byFree = availMb * 60 / 100;
            if (byFree < cap) cap = (int)Math.max(512, byFree);
            cap = cap / 64 * 64;
            AnyPlayLog.write("RAM total=" + totalMb + " MB, free=" + availMb + " MB");
            return cap;
        }
        catch (Exception e) {
            Log.e(TAG, "Couldn't read the RAM size", e);
            return 0;
        }
    }

    private void launchGame(Container container) {
        if (container == null) {
            Toast.makeText(this, "Couldn't create the game container.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        // Mount the game's folder as drive G: so a game can run from any folder.
        File gameDir = (new File(gamePath)).getParentFile();
        // F: = the plugin's own folder AnyPlay/AnyPlayUnity (the game's Player.log goes there, not into the game folder)
        File pluginDir = AnyPlayLog.dir();
        pluginDir.mkdirs();
        String drives = "G:" + gameDir.getPath() + "F:" + pluginDir.getPath() + Container.DEFAULT_DRIVES;

        container.setScreenSize(screenSize);
        container.setBox64Preset(box64Preset);
        // Turnip on Adreno phones (Winlator's own default). Also repairs a container created earlier with Vortek.
        String wantedDriver = GraphicsDrivers.getDefaultDriver(this);
        if (!wantedDriver.equals(container.getGraphicsDriver())) container.setGraphicsDriver(wantedDriver);
        container.setDrives(drives);
        // Empty = the app's default DXVK version; "1.10.3" can be tried through launch.cfg on weak GPUs.
        String dxConfig = dxvkVersion.isEmpty() ? "" : "version=" + dxvkVersion;
        // The on-screen gamepad layout and the graphics fix are saved per game: the zip, or the game's folder.
        String gameKey = gameZip != null ? gameZip : (gameDirExtra != null ? gameDirExtra : gameDir.getPath());
        boolean isWolf = UnityZipExtractor.isWolfGameDir(gameDir);
        // Wine's own ddraw (WineD3D) needs OpenGL, which this rootfs lacks. Off for every game, until a game closes with
        // "egl_init Failed to load libEGL.so.1": then XServerDisplayActivity flags it (GraphicsFix) and restarts it once
        // with the GDI renderer. (launch.cfg: ddraw_wrapper=cnc-ddraw forces cnc-ddraw, for testing only.)
        boolean useCncDdraw = ddrawWrapper.equals("cnc-ddraw");
        boolean useGdiRenderer = GraphicsFix.needsGdiRenderer(this, gameKey);
        if (useCncDdraw) dxConfig += (dxConfig.isEmpty() ? "" : ",") + "ddrawWrapper=cnc-ddraw";
        AnyPlayLog.write("graphics: ddraw=" + (useCncDdraw ? "cnc-ddraw" : "wine") + " d3d renderer=" + (useGdiRenderer ? "gdi" : "default"));
        // RAM limit: on a phone the GPU memory is the normal RAM. Without a limit the game is told it can use most of the
        // RAM as video memory, loads far too many textures and Android kills the game. Also used for Wolf RPG games, because
        // some of them draw with Direct3D (DXVK) too; the limit does nothing for games that do not use the GPU driver.
        int capMb = getMemoryCapMb();
        if (capMb > 0) {
            dxConfig += (dxConfig.isEmpty() ? "" : ",") + "maxDeviceMemory=" + capMb;
            String vulkanDriver = container.getGraphicsDriver().split(",")[0];
            String driverConfig = "maxDeviceMemory=" + capMb;
            // Vortek only: a config that is not empty also turns off its async shader compiling unless it is set again
            if (GraphicsDrivers.VORTEK.equals(vulkanDriver)) driverConfig += ",asyncPipelineCreation=1";
            // "|" = first part is for the Vulkan driver, second part (empty) for the OpenGL driver
            container.setGraphicsDriverConfig(driverConfig + "|");
        }
        else container.setGraphicsDriverConfig("");
        AnyPlayLog.write("memory cap: " + (capMb > 0 ? capMb + " MB" : "off"));
        container.setDXWrapperConfig(dxConfig);
        applyTestEnv(container);
        // Unity 6 games: taps / mouse need a helper DLL with this Wine version (see PointerFix)
        PointerFix.apply(this, container, gameDir, new File(gamePath).getName());
        // Wolf RPG games ask Windows for files with Japanese/Korean names (Data/tatie/....png). Wine only finds them when
        // its ANSI code page matches, which it takes from LC_ALL. Only set when the game folder really has such file
        // names: English-only games keep the default. The container is shared by all games, so our own value is removed
        // again for other games.
        String cjkLocale = isWolf ? detectFileNameLocale(gameDir, 0, new int[]{0}) : null;
        EnvVars localeVars = new EnvVars(container.getEnvVars());
        String current = localeVars.get("LC_ALL");
        boolean ours = "ja_JP.UTF-8".equals(current) || "ko_KR.UTF-8".equals(current);
        if (cjkLocale != null && (!localeVars.has("LC_ALL") || ours)) localeVars.put("LC_ALL", cjkLocale);
        else if (cjkLocale == null && ours) localeVars.remove("LC_ALL");
        // Real UTF-8 locale files for glibc (see WineLocale). Without them Wine reads Japanese file names as ASCII.
        String locPath = noLocale ? null : WineLocale.install(this);
        if (locPath != null) localeVars.put("LOCPATH", locPath);
        else localeVars.remove("LOCPATH");
        container.setEnvVars(localeVars.toString());
        AnyPlayLog.write("Locale files: " + (locPath != null ? locPath : "not available"));
        AnyPlayLog.write("Locale: " + (localeVars.has("LC_ALL") ? localeVars.get("LC_ALL") : "default"));
        container.saveData();

        // Saves go to /storage/emulated/0/AnyPlay/Saves/<name>/ like in the main AnyPlay app (see SaveRedirector).
        SaveRedirector.apply(container, gameDir, gameZip, gameDirExtra);

        if (AnyPlayLog.ENABLED) {
            SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(this);
            preferences.edit().putBoolean("enable_wine_debug", true).putInt("box64_logs", 1).apply();
            AnyPlayLog.write("container=" + container.id + " driver=" + container.getGraphicsDriver()
                + " screen=" + screenSize + " box64=" + box64Preset + " drives=" + drives);
            // Which Vulkan version the phone's driver reports, and which DXVK that makes the container use
            try {
                int vk = com.winlator.core.GPUHelper.vkGetApiVersion();
                String vulkanDriver = container.getGraphicsDriver().split(",")[0];
                AnyPlayLog.write("vulkan api=" + com.winlator.core.GPUHelper.vkVersionMajor(vk) + "." + com.winlator.core.GPUHelper.vkVersionMinor(vk)
                    + "." + com.winlator.core.GPUHelper.vkVersionPatch(vk) + " dxvk used=" + (dxvkVersion.isEmpty() ? com.winlator.core.DefaultVersion.DXVK(vulkanDriver) : dxvkVersion));
            }
            catch (Throwable t) {
                AnyPlayLog.write("vulkan api: unknown (" + t + ")");
            }
        }

        Intent intent = new Intent(this, XServerDisplayActivity.class);
        intent.putExtra("container_id", container.id);
        intent.putExtra("exec_path", gamePath);
        intent.putExtra("exec_args", gameArgs);
        intent.putExtra("thin_frame", thinWindowFrame);
        if (autoFullscreen) {
            intent.putExtra("auto_fullscreen_key", UnityZipExtractor.isWolfGameDir(gameDir) ? "F4" : "ALT_ENTER");
        }
        intent.putExtra("game_key", gameKey);
        // For the automatic restart (see GraphicsFix / RestartActivity)
        intent.putExtra("relaunch_intent", new Intent(getIntent()));
        intent.putExtra("is_wolf", isWolf);
        intent.putExtra("ddraw_fix_applied", useCncDdraw || useGdiRenderer);
        intent.putExtra("force_gdi_renderer", useGdiRenderer);
        startActivity(intent);
        finish();
    }

    /** Looks at the file names inside the game folder (up to 3 levels, max 20000 entries): ja_JP / ko_KR if some are Japanese / Korean, else null. */
    private static String detectFileNameLocale(File dir, int depth, int[] counter) {
        File[] files = dir.listFiles();
        if (files == null) return null;
        boolean han = false;
        for (File f : files) {
            if (++counter[0] > 20000) break;
            String n = f.getName();
            for (int i = 0; i < n.length(); i++) {
                char c = n.charAt(i);
                if (c < 128) continue;
                if ((c >= 0x3040 && c <= 0x30FF) || (c >= 0xFF66 && c <= 0xFF9F)) return "ja_JP.UTF-8";
                if ((c >= 0xAC00 && c <= 0xD7AF) || (c >= 0x1100 && c <= 0x11FF)) return "ko_KR.UTF-8";
                if (c >= 0x4E00 && c <= 0x9FFF) han = true;
            }
            if (f.isDirectory() && depth < 3) {
                String sub = detectFileNameLocale(f, depth + 1, counter);
                if (sub != null) return sub;
            }
        }
        return han ? "ja_JP.UTF-8" : null;
    }

    /** Debug: puts the launch.cfg env_vars into the container, and removes the ones of the previous launch. */
    private void applyTestEnv(Container container) {
        try {
            SharedPreferences prefs = getSharedPreferences("anyplay_test_env", MODE_PRIVATE);
            EnvVars envVars = new EnvVars(container.getEnvVars());
            for (String key : prefs.getString("keys", "").split(" ")) if (!key.isEmpty()) envVars.remove(key);

            StringBuilder keys = new StringBuilder();
            if (AnyPlayLog.ENABLED && !testEnv.isEmpty()) {
                EnvVars extra = new EnvVars(testEnv);
                for (String key : extra) {
                    envVars.put(key, extra.get(key));
                    keys.append(key).append(' ');
                }
            }
            prefs.edit().putString("keys", keys.toString().trim()).commit();
            container.setEnvVars(envVars.toString());
            if (keys.length() > 0) AnyPlayLog.write("Test env: " + testEnv);
        }
        catch (Exception e) {
            AnyPlayLog.write("Test env failed (use: env_vars=KEY=VALUE KEY2=VALUE): " + e);
        }
    }

    private void setStatus(String text) {
        if (statusView != null) statusView.setText(text);
    }

    private void buildLoadingUI() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#101114"));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);

        TextView title = new TextView(this);
        title.setText("AnyPlay");
        title.setTextColor(Color.WHITE);
        title.setTextSize(28);
        title.setGravity(Gravity.CENTER);
        box.addView(title);

        ProgressBar progressBar = new ProgressBar(this);
        progressBar.setIndeterminate(true);
        LinearLayout.LayoutParams pbParams = new LinearLayout.LayoutParams(120, 120);
        pbParams.topMargin = 40;
        box.addView(progressBar, pbParams);

        statusView = new TextView(this);
        statusView.setText("Loading...");
        statusView.setTextColor(Color.LTGRAY);
        statusView.setTextSize(14);
        statusView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tvParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tvParams.topMargin = 30;
        box.addView(statusView, tvParams);

        root.addView(box, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        setContentView(root);
    }
}
