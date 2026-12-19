package com.winlator;

import android.app.Activity;
import android.app.PictureInPictureParams;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import com.anyplay.engine.JsBridge;
import com.anyplay.overlay.OverlayController;
import android.widget.Spinner;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.preference.PreferenceManager;

import com.google.android.material.navigation.NavigationView;
import com.winlator.alsaserver.ALSAClient;
import com.winlator.container.AudioDrivers;
import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.container.DXWrappers;
import com.winlator.container.GraphicsDrivers;
import com.winlator.container.Shortcut;
import com.winlator.contentdialog.ActiveWindowsDialog;
import com.winlator.contentdialog.AudioDriverConfigDialog;
import com.winlator.contentdialog.ContentDialog;
import com.winlator.contentdialog.DXVKConfigDialog;
import com.winlator.contentdialog.DebugDialog;
import com.winlator.contentdialog.ScreenEffectDialog;
import com.winlator.contentdialog.TurnipConfigDialog;
import com.winlator.contentdialog.VKD3DConfigDialog;
import com.winlator.contentdialog.VirGLConfigDialog;
import com.winlator.contentdialog.WineD3DConfigDialog;
import com.winlator.core.AppUtils;
import com.winlator.core.DefaultVersion;
import com.winlator.core.EnvVars;
import com.winlator.core.FileUtils;
import com.winlator.core.GeneralComponents;
import com.winlator.core.KeyValueSet;
import com.winlator.core.LocaleHelper;
import com.winlator.core.PreloaderDialog;
import com.winlator.core.ProcessHelper;
import com.winlator.core.StringUtils;
import com.winlator.core.TarCompressorUtils;
import com.winlator.core.Win32AppWorkarounds;
import com.winlator.core.WineInfo;
import com.winlator.core.WineInstaller;
import com.winlator.core.WineRegistryEditor;
import com.winlator.core.WineStartMenuCreator;
import com.winlator.core.WineThemeManager;
import com.winlator.core.WineUtils;
import com.winlator.inputcontrols.ControlsProfile;
import com.winlator.inputcontrols.ExternalController;
import com.winlator.inputcontrols.InputControlsManager;
import com.winlator.math.Mathf;
import com.winlator.renderer.GLRenderer;
import com.winlator.services.ForegroundService;
import com.winlator.widget.FrameRating;
import com.winlator.widget.InputControlsView;
import com.winlator.widget.MagnifierView;
import com.winlator.widget.TouchpadView;
import com.winlator.widget.XServerView;
import com.winlator.winhandler.TaskManagerDialog;
import com.winlator.winhandler.WinHandler;
import com.winlator.xconnector.UnixSocketConfig;
import com.winlator.xenvironment.RootFS;
import com.winlator.xenvironment.XEnvironment;
import com.winlator.xenvironment.components.ALSAServerComponent;
import com.winlator.xenvironment.components.GuestProgramLauncherComponent;
import com.winlator.xenvironment.components.NetworkInfoUpdateComponent;
import com.winlator.xenvironment.components.PulseAudioComponent;
import com.winlator.xenvironment.components.SysVSharedMemoryComponent;
import com.winlator.xenvironment.components.VirGLRendererComponent;
import com.winlator.xenvironment.components.VortekRendererComponent;
import com.winlator.xenvironment.components.XServerComponent;
import com.winlator.xserver.Atom;
import com.winlator.xserver.Property;
import com.winlator.xserver.ScreenInfo;
import com.winlator.xserver.Window;
import com.winlator.xserver.WindowManager;
import com.winlator.xserver.XKeycode;
import com.winlator.xserver.XLock;
import com.winlator.xserver.XServer;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.concurrent.Executors;

public class XServerDisplayActivity extends AppCompatActivity implements NavigationView.OnNavigationItemSelectedListener {
    private XServerView xServerView;
    private InputControlsView inputControlsView;
    private TouchpadView touchpadView;
    private XEnvironment environment;
    private DrawerLayout drawerLayout;
    private Container container;
    private XServer xServer;
    private InputControlsManager inputControlsManager;
    private RootFS rootFS;
    private FrameRating frameRating;
    private Runnable editInputControlsCallback;
    private Shortcut shortcut;
    private String[] graphicsDriver = {GraphicsDrivers.DEFAULT_VULKAN_DRIVER, GraphicsDrivers.DEFAULT_OPENGL_DRIVER};
    private String audioDriver = Container.DEFAULT_AUDIO_DRIVER;
    private String dxwrapper = Container.DEFAULT_DXWRAPPER;
    private ScreenInfo screenInfo = new ScreenInfo(Container.DEFAULT_SCREEN_SIZE);
    private KeyValueSet[] dxwrapperConfig;
    private KeyValueSet[] graphicsDriverConfig = {new KeyValueSet(), new KeyValueSet()};
    private KeyValueSet audioDriverConfig;
    private String wincomponents;
    private WineInfo wineInfo;
    private final EnvVars envVars = new EnvVars();
    private EnvVars overrideEnvVars;
    private ClipboardManager clipboardManager;
    private SharedPreferences preferences;
    private final WinHandler winHandler = new WinHandler(this);
    private float globalCursorSpeed = 1.0f;
    private boolean capturePointerOnExternalMouse = true;
    private MagnifierView magnifierView;
    private DebugDialog debugDialog;
    public int frameRatingWindowId = -1;
    private Win32AppWorkarounds win32AppWorkarounds;
    private String screenEffectProfile;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        AppUtils.setActivityTheme(this);
        super.onCreate(savedInstanceState);
        AppUtils.hideSystemUI(this);
        AppUtils.keepScreenOn(this);
        setContentView(R.layout.xserver_display_activity);
        ForegroundService.startSession(this);

        final PreloaderDialog preloaderDialog = new PreloaderDialog(this);
        preferences = PreferenceManager.getDefaultSharedPreferences(this);
        boolean useAndroidClipboardOnWine = preferences.getBoolean("use_android_clipboard_on_wine", false);
        clipboardManager = useAndroidClipboardOnWine ? (ClipboardManager)getSystemService(CLIPBOARD_SERVICE) : null;

        drawerLayout = findViewById(R.id.DrawerLayout);
        drawerLayout.setOnApplyWindowInsetsListener((view, windowInsets) -> windowInsets.replaceSystemWindowInsets(0, 0, 0, 0));
        drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED);

        NavigationView navigationView = findViewById(R.id.NavigationView);
        ProcessHelper.removeAllDebugCallbacks();
        boolean enableLogs = preferences.getBoolean("enable_wine_debug", false) || preferences.getInt("box64_logs", 0) >= 1;
        if (enableLogs) ProcessHelper.addDebugCallback(debugDialog = new DebugDialog(this));
        AnyPlayLog.attachToProcessOutput();
        if (glFixWanted()) ProcessHelper.addDebugCallback(glErrorWatcher);
        Menu menu = navigationView.getMenu();
        menu.findItem(R.id.menu_item_logs).setVisible(enableLogs);
        navigationView.setNavigationItemSelectedListener(this);

        rootFS = RootFS.find(this);

        if (!isGenerateWineprefix()) {
            ContainerManager containerManager = new ContainerManager(this);
            container = containerManager.getContainerById(getIntent().getIntExtra("container_id", 0));
            containerManager.activateContainer(container);

            boolean wineprefixNeedsUpdate = container.getExtra("wineprefixNeedsUpdate").equals("t");
            if (wineprefixNeedsUpdate) {
                preloaderDialog.show(R.string.updating_system_files);
                WineUtils.updateWineprefix(this, (status) -> {
                    if (status == 0) {
                        container.putExtra("wineprefixNeedsUpdate", null);
                        container.putExtra("wincomponents", null);
                        container.saveData();
                        AppUtils.restartActivity(this);
                    }
                    else finish();
                });
                return;
            }

            win32AppWorkarounds = new Win32AppWorkarounds(this);

            String wineVersion = container.getWineVersion();
            wineInfo = WineInfo.fromIdentifier(this, wineVersion);

            if (wineInfo != WineInfo.MAIN_WINE_INFO) rootFS.setWinePath(wineInfo.path);

            String shortcutPath = getIntent().getStringExtra("shortcut_path");
            if (shortcutPath != null && !shortcutPath.isEmpty()) shortcut = new Shortcut(container, new File(shortcutPath));

            String graphicsDriver = container.getGraphicsDriver();
            audioDriver = container.getAudioDriver();
            String dxwrapper = container.getDXWrapper();
            wincomponents = container.getWinComponents();
            String dxwrapperConfig = container.getDXWrapperConfig();
            String graphicsDriverConfig = container.getGraphicsDriverConfig();
            audioDriverConfig = new KeyValueSet(container.getAudioDriverConfig());
            screenInfo = resolveScreenInfo(container.getScreenSize());

            if (shortcut != null) {
                graphicsDriver = shortcut.getExtra("graphicsDriver", container.getGraphicsDriver());
                audioDriver = shortcut.getExtra("audioDriver", container.getAudioDriver());
                dxwrapper = shortcut.getExtra("dxwrapper", container.getDXWrapper());
                wincomponents = shortcut.getExtra("wincomponents", container.getWinComponents());
                dxwrapperConfig = shortcut.getExtra("dxwrapperConfig", container.getDXWrapperConfig());
                graphicsDriverConfig = shortcut.getExtra("graphicsDriverConfig", container.getGraphicsDriverConfig());
                audioDriverConfig = new KeyValueSet(shortcut.getExtra("audioDriverConfig", container.getAudioDriverConfig()));
                screenInfo = resolveScreenInfo(shortcut.getExtra("screenSize", container.getScreenSize()));

                String dinputMapperType = shortcut.getExtra("dinputMapperType");
                if (!dinputMapperType.isEmpty()) winHandler.gamepadHandler.setDInputMapperType(Byte.parseByte(dinputMapperType));

                win32AppWorkarounds.applyStartupWorkarounds(!shortcut.wmClass.isEmpty() ? shortcut.wmClass : shortcut.path);
            }
            else {
                Intent intent = getIntent();
                if (intent.hasExtra("exec_path")) win32AppWorkarounds.applyStartupWorkarounds(FileUtils.getName(intent.getStringExtra("exec_path")));
            }

            this.graphicsDriver = GraphicsDrivers.parseIdentifiers(graphicsDriver);
            this.graphicsDriverConfig = GraphicsDrivers.parseConfigs(graphicsDriver, graphicsDriverConfig);
            this.dxwrapper = DXWrappers.parseIdentifier(dxwrapper);
            this.dxwrapperConfig = DXWrappers.parseConfigs(dxwrapper, dxwrapperConfig);
        }

        preloaderDialog.show(R.string.starting_up);

        // A game started by the AnyPlay app (exec_path): keep the loading screen until its first frame.
        // Safety net: close it after 3 minutes anyway, so a game that never draws cannot trap the screen.
        waitForGameFrame = getIntent().hasExtra("exec_path");
        if (waitForGameFrame) new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (preloaderDialog.isShowing()) AnyPlayLog.write("Loading screen: closed by the 3 minute safety timer (no game frame was seen)");
            preloaderDialog.close();
        }, 180000);

        inputControlsManager = new InputControlsManager(this);
        if (AnyPlayLog.ENABLED) startRamLog();
        xServer = new XServer(this, screenInfo);
        xServer.setWinHandler(winHandler);
        final boolean[] flags = {false, shortcut != null || getIntent().hasExtra("exec_path")};
        xServer.windowManager.addOnWindowModificationListener(new WindowManager.OnWindowModificationListener() {
            @Override
            public void onUpdateWindowContent(Window window) {
                if (window.id == frameRatingWindowId) frameRating.update();
                if (AnyPlayLog.ENABLED) logWindowEvent("draw", window);

                if (isGameDrawWindow(window)) {
                    int draws = gameDrawCount.incrementAndGet();
                    if (AnyPlayLog.ENABLED && (draws == 1 || draws == 10 || draws == 100 || draws == 1000)) AnyPlayLog.write("Game draw #" + draws + " (window " + window.id + ")");

                    // Game started by AnyPlay: the loading screen stays until the game draws its first frame.
                    if (!gameFrameShown && waitForGameFrame) {
                        gameFrameShown = true;
                        AnyPlayLog.write("Loading screen: first game frame, closing");
                        preloaderDialog.closeOnUiThread();
                    }
                }
            }

            @Override
            public void onMapWindow(Window window) {
                if (AnyPlayLog.ENABLED) logWindowEvent("map", window);
                if (!flags[0] && window.isRenderable() && !window.getClassName().isEmpty()) {
                    updateCursorVisibility();
                    if (!waitForGameFrame) preloaderDialog.closeOnUiThread();
                    flags[0] = true;
                }

                if (flags[1] && window.attributes.isViewable() && window.isDesktopWindow()) {
                    window.attributes.setViewable(false);
                    if (window.attributes.isEnabled()) window.disableAllDescendants();
                }

                if (win32AppWorkarounds != null) win32AppWorkarounds.applyWindowWorkarounds(window);
                changeFrameRatingVisibility(window, true);

                // Switch the game to full screen once (its own key), so the Windows title bar goes away.
                String fullscreenKey = getIntent().getStringExtra("auto_fullscreen_key");
                if (!autoF4Started && fullscreenKey != null && isGameAppWindow(window)) {
                    autoF4Started = true;
                    startAutoFullscreenF4(fullscreenKey);
                }
            }

            @Override
            public void onUnmapWindow(Window window) {
                changeFrameRatingVisibility(window, false);
            }
        });

        setupUI();

        Executors.newSingleThreadExecutor().execute(() -> {
            if (!isGenerateWineprefix()) {
                setupWineSystemFiles();
                applyWindowFrameMetrics(getIntent().getBooleanExtra("thin_frame", false));
                extractGraphicsDriverFiles();
                changeWineAudioDriver();
            }
            setupXEnvironment();
        });
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.setSystemLocale(newBase));
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == MainActivity.EDIT_INPUT_CONTROLS_REQUEST_CODE && resultCode == Activity.RESULT_OK) {
            if (editInputControlsCallback != null) {
                editInputControlsCallback.run();
                editInputControlsCallback = null;
            }
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);

        if (hasFocus) {
            if (capturePointerOnExternalMouse) {
                // Captured events are delivered to the focused view.
                View captureView = inputControlsView.getVisibility() == View.VISIBLE ? inputControlsView : touchpadView;
                if (captureView.requestFocus()) captureView.requestPointerCapture();
            }

            if (winHandler != null && clipboardManager != null && clipboardManager.hasPrimaryClip()) {
                ClipData primaryClip = clipboardManager.getPrimaryClip();
                if (primaryClip != null && primaryClip.getItemCount() > 0) {
                    winHandler.setClipboardData(primaryClip.getItemAt(0).getText().toString());
                }
            }
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (environment != null) {
            xServerView.onResume();
            environment.onResume();
        }
        ForegroundService.onResumeSession(this);
    }

    @Override
    public void onPause() {
        if (overlayController != null) overlayController.releaseAllKeys();
        ForegroundService.onPauseSession(this);
        super.onPause();
        if (environment != null && !isInPictureInPictureMode()) {
            environment.onPause();
            xServerView.onPause();
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode, Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        ForegroundService.setPipMode(isInPictureInPictureMode);
    }

    private Handler ramLogHandler;
    private Runnable ramLogTask;
    private int ramLogTick = 0;
    private static final java.util.regex.Pattern SMAPS_HEADER =
        java.util.regex.Pattern.compile("^([0-9a-f]+)-[0-9a-f]+\\s+(\\S+)\\s+\\S+\\s+\\S+\\s+\\S+\\s*(.*)$");

    /** Debug only: value of one line of /proc/meminfo in MB (0 when missing). */
    private static long memInfoMb(java.util.List<String> lines, String key) {
        for (String line : lines) {
            if (line.startsWith(key + ":")) {
                try { return Long.parseLong(line.substring(key.length() + 1).trim().split("\\s+")[0]) / 1024; }
                catch (Exception e) { return 0; }
            }
        }
        return 0;
    }

    /** Debug only: what a process holds in RAM and in swap, grouped by what the memory is (file name, [anon], [anon exec] ...). */
    private static String smapsSummary(int pid) {
        java.util.HashMap<String, long[]> groups = new java.util.HashMap<>();
        try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.FileReader("/proc/" + pid + "/smaps"))) {
            String key = "?";
            String line;
            while ((line = reader.readLine()) != null) {
                java.util.regex.Matcher m = SMAPS_HEADER.matcher(line);
                if (m.matches()) {
                    String perms = m.group(2);
                    String path = m.group(3).trim();
                    if (path.isEmpty()) {
                        // Under 4 GB = memory of the 32-bit game itself, above = memory of Box64 / Wine (JIT code, tables)
                        boolean low = m.group(1).length() <= 8;
                        path = ((perms.length() > 2 && perms.charAt(2) == 'x') ? "[anon exec" : "[anon") + (low ? " <4GB]" : " >4GB]");
                    }
                    else if (path.length() > 40) path = "..." + path.substring(path.length() - 37);
                    key = path;
                }
                else if (line.startsWith("Rss:") || line.startsWith("Swap:")) {
                    long kb = Long.parseLong(line.substring(line.indexOf(':') + 1).trim().split("\\s+")[0]);
                    long[] g = groups.get(key);
                    if (g == null) { g = new long[2]; groups.put(key, g); }
                    g[line.startsWith("Rss:") ? 0 : 1] += kb;
                }
            }
        }
        catch (Exception e) { return "not readable (" + e.getClass().getSimpleName() + ")"; }

        StringBuilder out = new StringBuilder();
        for (int n = 0; n < 6 && !groups.isEmpty(); n++) {
            String best = null;
            for (java.util.Map.Entry<String, long[]> e : groups.entrySet()) {
                if (best == null || e.getValue()[0] + e.getValue()[1] > groups.get(best)[0] + groups.get(best)[1]) best = e.getKey();
            }
            long[] g = groups.remove(best);
            out.append(n > 0 ? " | " : "").append(best).append(" ram ").append(g[0] / 1024).append("MB swap ").append(g[1] / 1024).append("MB");
        }
        return out.toString();
    }

    /**
     * Debug only: every 10 s the log gets the RAM state of the phone, the RAM of the 3 biggest processes of the app
     * (app, Wine, Box64) split into anonymous / file / shared, the graphics memory of the app, and the battery temperature.
     * Every 30 s it also shows what the biggest process holds (RAM and swap, by kind of memory).
     * The log is forced onto the storage each time, so the last lines survive when the phone switches off.
     */
    private void startRamLog() {
        ramLogHandler = new Handler(Looper.getMainLooper());
        final int myUid = android.os.Process.myUid();
        ramLogTask = new Runnable() {
            @Override
            public void run() {
                final int tick = ramLogTick++;
                new Thread(() -> {
                    try {
                        android.app.ActivityManager am = (android.app.ActivityManager)getSystemService(Context.ACTIVITY_SERVICE);
                        android.app.ActivityManager.MemoryInfo info = new android.app.ActivityManager.MemoryInfo();
                        am.getMemoryInfo(info);

                        // Every process of this app: name + RAM split (anonymous / file / shared), in MB
                        long totalKb = 0;
                        java.util.ArrayList<long[]> rows = new java.util.ArrayList<>();
                        java.util.ArrayList<String> names = new java.util.ArrayList<>();
                        File[] procs = new File("/proc").listFiles();
                        if (procs != null) for (File proc : procs) {
                            if (!proc.getName().matches("\\d+")) continue;
                            try {
                                int uid = -1;
                                long rss = 0, anon = 0, file = 0, shmem = 0;
                                for (String line : FileUtils.readLines(new File(proc, "status"))) {
                                    if (line.startsWith("Uid:")) uid = Integer.parseInt(line.substring(4).trim().split("\\s+")[0]);
                                    else if (line.startsWith("VmRSS:")) rss = Long.parseLong(line.substring(6).trim().split("\\s+")[0]);
                                    else if (line.startsWith("RssAnon:")) anon = Long.parseLong(line.substring(8).trim().split("\\s+")[0]);
                                    else if (line.startsWith("RssFile:")) file = Long.parseLong(line.substring(8).trim().split("\\s+")[0]);
                                    else if (line.startsWith("RssShmem:")) shmem = Long.parseLong(line.substring(9).trim().split("\\s+")[0]);
                                }
                                if (uid != myUid) continue;
                                totalKb += rss;
                                // The .exe in the command line (GamePro.exe), else the first word
                                String name = "?";
                                try {
                                    String[] words = FileUtils.readString(new File(proc, "cmdline")).replace('\0', ' ').trim().split("\\s+");
                                    name = words[0];
                                    for (String word : words) if (word.toLowerCase(java.util.Locale.US).endsWith(".exe")) name = word;
                                    name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
                                    if (name.length() > 24) name = name.substring(0, 24);
                                } catch (Exception ignored) {}
                                rows.add(new long[]{rss, anon, file, shmem, Long.parseLong(proc.getName())});
                                names.add(name);
                            }
                            catch (Exception ignored) {}
                        }
                        StringBuilder top = new StringBuilder();
                        int biggestPid = -1;
                        for (int n = 0; n < 3 && !rows.isEmpty(); n++) {
                            int best = 0;
                            for (int i = 1; i < rows.size(); i++) if (rows.get(i)[0] > rows.get(best)[0]) best = i;
                            long[] r = rows.remove(best);
                            if (n == 0) biggestPid = (int)r[4];
                            top.append(n > 0 ? " | " : "").append(names.remove(best)).append(" ").append(r[0] / 1024)
                                .append("MB (anon ").append(r[1] / 1024).append(" file ").append(r[2] / 1024).append(" shm ").append(r[3] / 1024).append(")");
                        }

                        // Whole phone: swap (zram) in use and its size, shared memory (graphics buffers), reclaimable cache
                        java.util.List<String> mem = FileUtils.readLines(new File("/proc/meminfo"));
                        long swapTotal = memInfoMb(mem, "SwapTotal");
                        long swapUsed = swapTotal - memInfoMb(mem, "SwapFree");

                        // Graphics memory of the app process itself (what Android counts for it)
                        String graphics = "?";
                        try {
                            android.os.Debug.MemoryInfo dbg = new android.os.Debug.MemoryInfo();
                            android.os.Debug.getMemoryInfo(dbg);
                            String g = dbg.getMemoryStat("summary.graphics");
                            if (g != null) graphics = (Long.parseLong(g) / 1024) + "MB";
                        } catch (Exception ignored) {}

                        // Battery temperature: a hot phone can switch itself off
                        String temp = "?";
                        try {
                            Intent battery = registerReceiver(null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                            if (battery != null) temp = (battery.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0) + "C";
                            if (android.os.Build.VERSION.SDK_INT >= 29) {
                                android.os.PowerManager pm = (android.os.PowerManager)getSystemService(Context.POWER_SERVICE);
                                temp += " thermal=" + pm.getCurrentThermalStatus();
                            }
                        } catch (Exception ignored) {}

                        AnyPlayLog.write("RAM: phone free=" + (info.availMem / 1048576) + " MB" + (info.lowMemory ? " (LOW)" : "")
                            + ", game total=" + (totalKb / 1024) + " MB, draws=" + gameDrawCount.get());
                        AnyPlayLog.write("RAM+: swap used=" + swapUsed + " of " + swapTotal + " MB, shmem=" + memInfoMb(mem, "Shmem") + " MB, cached=" + memInfoMb(mem, "Cached")
                            + " MB, app graphics=" + graphics + ", battery=" + temp);
                        AnyPlayLog.write("RAM top: " + top);
                        AnyPlayLog.sync();
                        if (tick % 3 == 2 && biggestPid > 0) {
                            AnyPlayLog.write("RAM map (biggest process): " + smapsSummary(biggestPid));
                            AnyPlayLog.sync();
                        }
                    }
                    catch (Exception ignored) {}
                }).start();
                ramLogHandler.postDelayed(this, 10000);
            }
        };
        ramLogHandler.postDelayed(ramLogTask, 10000);
    }

    @Override
    protected void onDestroy() {
        if (ramLogHandler != null && ramLogTask != null) ramLogHandler.removeCallbacks(ramLogTask);
        winHandler.stop();
        if (environment != null) environment.stopEnvironmentComponents();
        ForegroundService.stopSession(this);
        super.onDestroy();
    }

    private android.app.Dialog closeGameDialog;
    private OverlayController overlayController;

    /** Key from the on-screen gamepad / keyboard -> X server. */
    private void sendVirtualKey(boolean down, int keyCode, int metaState) {
        KeyEvent event = new KeyEvent(0, 0, down ? KeyEvent.ACTION_DOWN : KeyEvent.ACTION_UP, keyCode, 0, metaState);
        xServer.keyboard.onKeyEvent(event);
    }

    @Override
    public void onBackPressed() {
        if (overlayController != null && overlayController.handleBack()) return; // leaves the layout editor
        if (closeGameDialog != null && closeGameDialog.isShowing()) {
            closeGameDialog.dismiss();
            return;
        }
        closeGameDialog = CloseGameDialog.show(this, this::exit);
    }

    @Override
    public boolean onNavigationItemSelected(@NonNull MenuItem item) {
        final GLRenderer renderer = xServerView.getRenderer();
        switch (item.getItemId()) {
            case R.id.menu_item_keyboard:
                AppUtils.showKeyboard(this);
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_input_controls:
                showInputControlsDialog();
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_toggle_fullscreen:
                renderer.toggleFullscreen();
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_task_manager:
                (new TaskManagerDialog(this)).show();
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_active_windows:
                (new ActiveWindowsDialog(this)).show();
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_magnifier:
                if (magnifierView == null) {
                    final FrameLayout container = findViewById(R.id.FLXServerDisplay);
                    magnifierView = new MagnifierView(this);
                    magnifierView.setZoomButtonCallback((value) -> {
                        renderer.setMagnifierZoom(Mathf.clamp(renderer.getMagnifierZoom() + value, 1.0f, 3.0f));
                        magnifierView.setZoomValue(renderer.getMagnifierZoom());
                    });
                    magnifierView.setZoomValue(renderer.getMagnifierZoom());
                    magnifierView.setHideButtonCallback(() -> {
                        container.removeView(magnifierView);
                        magnifierView = null;
                    });
                    container.addView(magnifierView);
                }
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_screen_effect:
                (new ScreenEffectDialog(this)).show();
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_pip_mode:
                PictureInPictureParams pipParams = (new PictureInPictureParams.Builder())
                    .setAspectRatio(screenInfo.aspectRatio())
                    .build();
                enterPictureInPictureMode(pipParams);
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_logs:
                debugDialog.show();
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_touchpad_help:
                showTouchpadHelpDialog();
                break;
            case R.id.menu_item_exit:
                exit();
                break;
        }
        return true;
    }

    public SharedPreferences getPreferences() {
        return preferences;
    }

    // ---- Wolf RPG: automatic GDI renderer fix (see GraphicsFix) -------------------

    private final java.util.concurrent.atomic.AtomicBoolean glFixStarted = new java.util.concurrent.atomic.AtomicBoolean(false);

    /** Only a Wolf game that was started WITHOUT cnc-ddraw, by the plugin's own LaunchActivity, can be fixed this way. */
    private boolean glFixWanted() {
        Intent i = getIntent();
        return i.hasExtra("relaunch_intent") && i.getBooleanExtra("is_wolf", false) && !i.getBooleanExtra("ddraw_fix_applied", false);
    }

    /** Looks at the Wine output for "no OpenGL" errors. */
    private final com.winlator.core.Callback<String> glErrorWatcher = new com.winlator.core.Callback<String>() {
        @Override
        public void call(String line) {
            if (line == null || glFixStarted.get()) return;
            if (!line.contains("Failed to load libEGL") && !line.contains("Unable to activate OpenGL context")) return;
            if (!glFixStarted.compareAndSet(false, true)) return;

            GraphicsFix.markGdiRenderer(XServerDisplayActivity.this, getIntent().getStringExtra("game_key"));
            AnyPlayLog.write("No OpenGL for this Wolf game -> restarting it once with the GDI renderer");
            // Right here, not on the UI thread: the game ends by itself a moment after this error and the app
            // exits with it, so a later restart would never run.
            launchRestart();
        }
    };

    private final java.util.concurrent.atomic.AtomicBoolean restartLaunched = new java.util.concurrent.atomic.AtomicBoolean(false);

    /** Starts RestartActivity (own process), which kills this process and opens the game's launch Intent again. Safe from any thread. */
    private void launchRestart() {
        if (!restartLaunched.compareAndSet(false, true)) return;
        Intent target = getIntent().getParcelableExtra("relaunch_intent");
        if (target == null) {
            AnyPlayLog.write("Restart: no launch intent to restart with");
            return;
        }
        try {
            Intent restart = new Intent(this, RestartActivity.class);
            restart.putExtra(RestartActivity.EXTRA_PID, android.os.Process.myPid());
            restart.putExtra(RestartActivity.EXTRA_TARGET, target);
            startActivity(restart);
            AnyPlayLog.write("Restart: started");
        }
        catch (Exception e) {
            AnyPlayLog.write("Restart failed: " + e);
        }
    }

    private void exit() {
        if (glFixStarted.get()) launchRestart();
        if (overlayController != null) overlayController.shutdown();
        winHandler.stop();
        if (environment != null) environment.stopEnvironmentComponents();
        ForegroundService.stopSession(this);
        finishAndRemoveTask();
        Runtime.getRuntime().exit(0);
    }

    private void setupWineSystemFiles() {
        String appVersion = String.valueOf(AppUtils.getVersionCode(this));
        String rfsVersion = String.valueOf(rootFS.getVersion());
        boolean containerDataChanged = false;

        boolean wineprefixWasUpdated = WineUtils.isWineprefixWasUpdated(container);
        if (!container.getExtra("appVersion").equals(appVersion) || !container.getExtra("rfsVersion").equals(rfsVersion) || wineprefixWasUpdated) {
            applyGeneralPatches(container);
            container.putExtra("appVersion", appVersion);
            container.putExtra("rfsVersion", rfsVersion);
            containerDataChanged = true;
        }

        if (verifyUserRegistry()) containerDataChanged = true;
        if (extractDXWrapperFiles()) containerDataChanged = true;

        if (!wincomponents.equals(container.getExtra("wincomponents"))) {
            extractWinComponentFiles();
            container.putExtra("wincomponents", wincomponents);
            containerDataChanged = true;
        }

        String desktopTheme = container.getDesktopTheme();
        if (!(desktopTheme+","+xServer.screenInfo).equals(container.getExtra("desktopTheme"))) {
            WineThemeManager.apply(this, new WineThemeManager.ThemeInfo(desktopTheme), xServer.screenInfo);
            container.putExtra("desktopTheme", desktopTheme+","+xServer.screenInfo);
            containerDataChanged = true;
        }

        WineStartMenuCreator.create(this, container);
        WineUtils.createDosdevicesSymlinks(container, true);

        String startupSelection = String.valueOf(container.getStartupSelection());
        if (!startupSelection.equals(container.getExtra("startupSelection")) || wineprefixWasUpdated) {
            WineUtils.changeServicesStatus(container, container.getStartupSelection());
            container.putExtra("startupSelection", startupSelection);
            containerDataChanged = true;
        }

        boolean openAndroidBrowserFromWine = preferences.getBoolean("open_android_browser_from_wine", true);
        String openAndroidBrowserFromWineStr = openAndroidBrowserFromWine ? "t" : "f";
        if (!openAndroidBrowserFromWineStr.equals(container.getExtra("openAndroidBrowserFromWine")) || wineprefixWasUpdated) {
            WineUtils.changeBrowsersRegistryKey(container, openAndroidBrowserFromWine);
            container.putExtra("openAndroidBrowserFromWine", openAndroidBrowserFromWineStr);
            containerDataChanged = true;
        }

        if (containerDataChanged) container.saveData();
    }

    // ---- Wolf RPG: thin window frame ------------------------------------------

    /**
     * Wine draws the title bar and border of a game window itself, and its size comes from the registry key
     * Control Panel\Desktop\WindowMetrics. With thin = true the caption height and border width are set to 0,
     * so the frame shrinks to a thin line; thin = false removes those values again (Wine then uses its normal
     * sizes), so other games are not affected. Must run before Wine starts.
     */
    private void applyWindowFrameMetrics(boolean thin) {
        String key = "Control Panel\\Desktop\\WindowMetrics";
        String[] names = {"CaptionHeight", "SmCaptionHeight", "CaptionWidth", "SmCaptionWidth", "BorderWidth", "PaddedBorderWidth"};
        File userRegFile = new File(rootFS.getRootDir(), RootFS.WINEPREFIX+"/user.reg");
        try (WineRegistryEditor registryEditor = new WineRegistryEditor(userRegFile)) {
            for (String name : names) {
                if (thin) registryEditor.setStringValue(key, name, "0");
                else registryEditor.removeValue(key, name);
            }
        }
        AnyPlayLog.write("Window frame: " + (thin ? "thin (caption/border = 0)" : "normal"));
    }

    // ---- Wolf RPG: automatic F4 (full screen) ---------------------------------

    private boolean autoF4Started = false;
    private boolean waitForGameFrame = false;
    private final java.util.concurrent.atomic.AtomicInteger gameDrawCount = new java.util.concurrent.atomic.AtomicInteger();
    private boolean gameFrameShown = false;

    /** Debug (log.txt): the first events of each window, to see why the loading screen stays or closes. */
    private final java.util.concurrent.ConcurrentHashMap<String, Integer> loggedWindowEvents = new java.util.concurrent.ConcurrentHashMap<>();

    private void logWindowEvent(String event, Window window) {
        try {
            String key = event + window.id;
            Integer count = loggedWindowEvents.get(key);
            int n = count == null ? 0 : count;
            if (n >= (event.equals("map") ? 1 : 2) || loggedWindowEvents.size() > 60) return;
            loggedWindowEvents.put(key, n + 1);
            Window parent = window.getParent();
            AnyPlayLog.write("Window " + event + ": id=" + window.id + " class=" + window.getClassName() + " name=" + window.getName()
                + " size=" + window.getWidth() + "x" + window.getHeight() + " app=" + window.isApplicationWindow() + " gameApp=" + isGameAppWindow(window)
                + " surface=" + window.isSurface() + " parentApp=" + (parent != null && parent.isApplicationWindow())
                + " parent=" + (parent == null ? "none" : parent.id + "/" + parent.getClassName())
                + " gameDraw=" + isGameDrawWindow(window));
        }
        catch (Throwable ignored) {}
    }

    /**
     * The game's main window. Window.isApplicationWindow() also needs a window TITLE, but a game whose title is
     * Japanese (Wolf RPG) arrives here with an EMPTY title, so the loading screen and the automatic full screen never
     * found it. Such a window is accepted by its class name (the exe name) instead.
     */
    private boolean isGameAppWindow(Window window) {
        if (window.isApplicationWindow()) return true;
        if (window.isDesktopWindow() || !window.isRenderable()) return false;
        String className = window.getClassName();
        // Only top-level windows carry a class (WM_CLASS = the exe name). The game window is a child of the root window
        // or, with the Wine virtual desktop we start, of the desktop window, so the parent is not checked.
        return className != null && !className.isEmpty();
    }

    /** A window the game draws its frames into: its top-level window, or the surface window inside it. */
    private boolean isGameDrawWindow(Window window) {
        if (window.getWidth() < ScreenInfo.MIN_WIDTH || window.getHeight() < ScreenInfo.MIN_HEIGHT) return false;
        if (isGameAppWindow(window) || window.isSurface()) return true;
        Window parent = window.getParent();
        return parent != null && isGameAppWindow(parent);
    }

    /**
     * Presses the game's full screen key (F4 for Wolf RPG, Alt+Enter otherwise) once the game is READY for it.
     * A game that is still loading ignores the key, or answers it late, so we do not press on a timer. Instead we
     * count the frames the game draws and press only after it has drawn at least 6 frames per second for 3
     * seconds in a row, which means its main loop is running. If the window did not change 5 seconds after a
     * press, it waits for the game to draw steadily again and presses again, at most 3 times. It gives up after
     * 5 minutes, and never presses when the window already fills the screen (so a game that starts in full
     * screen is not switched back to a window).
     */
    private void startAutoFullscreenF4(final String key) {
        final Handler handler = new Handler(Looper.getMainLooper());
        // 0 = ticks (every 0.5 s), 1 = presses, 2 = steady ticks, 3 = last draw count, 4 = tick when we may look/press again
        final int[] state = {0, 0, 0, gameDrawCount.get(), 0};
        final int[] before = {0, 0, 0, 0}; // x, y, width, height before the last press

        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (isFinishing() || isDestroyed()) return;
                state[0]++;
                int draws = gameDrawCount.get();
                state[2] = (draws - state[3] >= 3) ? state[2] + 1 : 0;
                state[3] = draws;

                if (state[0] > 600) {
                    AnyPlayLog.write("Auto fullscreen: gave up after 5 minutes");
                    return;
                }
                if (state[0] >= state[4]) {
                    Window game = findGameWindow();
                    if (game != null) {
                        if (game.getWidth() >= xServer.screenInfo.width && game.getHeight() >= xServer.screenInfo.height) {
                            AnyPlayLog.write("Auto fullscreen: window fills the screen (" + game.getWidth() + "x" + game.getHeight() + ")");
                            return;
                        }
                        if (state[1] > 0 && (game.getX() != before[0] || game.getY() != before[1]
                                || game.getWidth() != before[2] || game.getHeight() != before[3])) {
                            AnyPlayLog.write("Auto fullscreen: worked, window is now " + game.getWidth() + "x" + game.getHeight()
                                    + " at " + game.getX() + "," + game.getY());
                            return;
                        }
                        if (state[1] >= 3) {
                            AnyPlayLog.write("Auto fullscreen: window did not change after 3 tries (" + game.getWidth() + "x" + game.getHeight() + ")");
                            return;
                        }
                        if (state[2] >= 6) { // the game has been drawing steadily for 3 seconds
                            state[1]++;
                            before[0] = game.getX();
                            before[1] = game.getY();
                            before[2] = game.getWidth();
                            before[3] = game.getHeight();
                            AnyPlayLog.write("Auto fullscreen: " + key + " press " + state[1] + " after " + (state[0] / 2) + "s, window "
                                    + game.getName() + " " + game.getWidth() + "x" + game.getHeight() + " at " + game.getX() + "," + game.getY());
                            pressFullscreenKey(handler, key);
                            state[2] = 0;
                            state[4] = state[0] + 10; // look at the result after 5 seconds
                        }
                    }
                }
                handler.postDelayed(this, 500);
            }
        }, 500);
    }

    /** Presses the game's full screen key: "F4" (Wolf RPG) or "ALT_ENTER" (Alt+Enter, Unity and most other games). */
    private void pressFullscreenKey(Handler handler, String key) {
        if (key.equals("ALT_ENTER")) {
            xServer.injectKeyPress(XKeycode.KEY_ALT_L);
            handler.postDelayed(() -> xServer.injectKeyPress(XKeycode.KEY_ENTER), 80);
            handler.postDelayed(() -> xServer.injectKeyRelease(XKeycode.KEY_ENTER), 200);
            handler.postDelayed(() -> xServer.injectKeyRelease(XKeycode.KEY_ALT_L), 280);
        }
        else {
            xServer.injectKeyPress(XKeycode.KEY_F4);
            handler.postDelayed(() -> xServer.injectKeyRelease(XKeycode.KEY_F4), 120);
        }
    }

    /** The biggest visible application window that is not the Wine desktop. */
    private Window findGameWindow() {
        Window best = null;
        long bestArea = 0;
        try (XLock lock = xServer.lock(XServer.Lockable.WINDOW_MANAGER)) {
            java.util.ArrayList<Window> candidates = new java.util.ArrayList<>();
            for (Window child : xServer.windowManager.rootWindow.getChildren()) {
                candidates.add(child);
                if (child.isDesktopWindow()) candidates.addAll(child.getChildren());
            }
            for (Window child : candidates) {
                if (!child.attributes.isMapped() || !isGameAppWindow(child) || child.isDesktopWindow()) continue;
                long area = (long)child.getWidth() * child.getHeight();
                if (area > bestArea) {
                    best = child;
                    bestArea = area;
                }
            }
        }
        return best;
    }

    private void setupXEnvironment() {
        String rootPath = rootFS.getRootDir().getPath();
        envVars.put("MESA_DEBUG", "silent");
        envVars.put("MESA_NO_ERROR", "1");
        envVars.put("WINEPREFIX", rootPath+RootFS.WINEPREFIX);
        envVars.put("WINE_DO_NOT_CREATE_DXGI_DEVICE_MANAGER", "1");

        boolean enableWineDebug = preferences.getBoolean("enable_wine_debug", false);
        String wineDebugChannels = preferences.getString("wine_debug_channels", SettingsFragment.DEFAULT_WINE_DEBUG_CHANNELS);
        envVars.put("WINEDEBUG", enableWineDebug && !wineDebugChannels.isEmpty() ? "+"+wineDebugChannels.replace(",", ",+") : (glFixWanted() ? "-all,err+wgl,err+winediag" : "-all"));

        // Set by the automatic fix (GraphicsFix): WineD3D without OpenGL
        if (getIntent().getBooleanExtra("force_gdi_renderer", false)) envVars.put("WINE_D3D_CONFIG", "renderer=gdi");

        FileUtils.clear(rootFS.getTmpDir());

        GuestProgramLauncherComponent guestProgramLauncherComponent = new GuestProgramLauncherComponent();

        if (container != null) {
            if (container.getHUDMode() == FrameRating.Mode.FULL.ordinal()) envVars.put("X11_WND_GPU_INFO", "1");

            String desktopName = shortcut != null || getIntent().hasExtra("exec_path") ? "nogui" : "shell";
            String guestExecutable = "wine explorer /desktop="+desktopName+","+xServer.screenInfo+" "+getWineStartCommand();
            guestProgramLauncherComponent.setGuestExecutable(guestExecutable);

            envVars.putAll(container.getEnvVars());
            if (shortcut != null) envVars.putAll(shortcut.getExtra("envVars"));
            if (!envVars.has("WINEESYNC")) envVars.put("WINEESYNC", "1");

            // Japanese/Korean/Chinese exe names: Wine must use the matching ANSI code page,
            // otherwise winhandler.exe gets "?" instead of the name and shows "Invalid name."
            if (!envVars.has("LC_ALL")) {
                String cjkLocale = getCjkLocaleForExecPath();
                if (cjkLocale != null) envVars.put("LC_ALL", cjkLocale);
            }

            guestProgramLauncherComponent.setBox64Preset(shortcut != null ? shortcut.getExtra("box64Preset", container.getBox64Preset()) : container.getBox64Preset());
        }

        environment = new XEnvironment(this, rootFS);
        environment.addComponent(new SysVSharedMemoryComponent(xServer, UnixSocketConfig.create(rootPath, UnixSocketConfig.SYSVSHM_SERVER_PATH)));
        environment.addComponent(new XServerComponent(xServer, UnixSocketConfig.create(rootPath, UnixSocketConfig.XSERVER_PATH)));
        environment.addComponent(new NetworkInfoUpdateComponent());

        if (audioDriver.equals(AudioDrivers.ALSA)) {
            envVars.put("ANDROID_ALSA_SERVER", rootPath+UnixSocketConfig.ALSA_SERVER_PATH);
            envVars.put("ANDROID_ASERVER_USE_SHM", ALSAClient.USE_SHARED_MEMORY ? "true" : "false");

            ALSAClient.Options options = ALSAClient.Options.fromKeyValueSet(audioDriverConfig);
            environment.addComponent(new ALSAServerComponent(UnixSocketConfig.create(rootPath, UnixSocketConfig.ALSA_SERVER_PATH), options));
        }
        else if (audioDriver.equals(AudioDrivers.PULSEAUDIO)) {
            PulseAudioComponent pulseAudioComponent = new PulseAudioComponent(UnixSocketConfig.create(rootPath, UnixSocketConfig.PULSE_SERVER_PATH));
            envVars.put("PULSE_SERVER", rootPath+UnixSocketConfig.PULSE_SERVER_PATH);

            if (!audioDriverConfig.isEmpty()) {
                envVars.put("PULSE_LATENCY_MSEC", audioDriverConfig.getInt("latencyMillis", AudioDriverConfigDialog.DEFAULT_LATENCY_MILLIS));
                pulseAudioComponent.setVolume(audioDriverConfig.getFloat("volume", AudioDriverConfigDialog.DEFAULT_VOLUME));
                pulseAudioComponent.setPerformanceMode(audioDriverConfig.getInt("performanceMode", AudioDriverConfigDialog.DEFAULT_PERFORMANCE_MODE));
            }
            else envVars.put("PULSE_LATENCY_MSEC", AudioDriverConfigDialog.DEFAULT_LATENCY_MILLIS);
            environment.addComponent(pulseAudioComponent);
        }

        if (graphicsDriver[0].equals(GraphicsDrivers.VORTEK)) {
            VortekRendererComponent.Options options = VortekRendererComponent.Options.fromKeyValueSet(this, graphicsDriverConfig[0]);
            VortekRendererComponent vortekRendererComponent = new VortekRendererComponent(xServer, UnixSocketConfig.create(rootPath, UnixSocketConfig.VORTEK_SERVER_PATH), options);
            environment.addComponent(vortekRendererComponent);
        }
        if (graphicsDriver[1].equals(GraphicsDrivers.VIRGL)) {
            environment.addComponent(new VirGLRendererComponent(xServer, UnixSocketConfig.create(rootPath, UnixSocketConfig.VIRGL_SERVER_PATH)));
        }

        guestProgramLauncherComponent.setEnvVars(envVars);
        guestProgramLauncherComponent.setTerminationCallback((status) -> exit());
        environment.addComponent(guestProgramLauncherComponent);

        if (isGenerateWineprefix()) {
            wineInfo = getIntent().getParcelableExtra("wine_info");
            if (wineInfo != null) WineInstaller.generateWineprefix(wineInfo, environment);
        }
        if (overrideEnvVars != null) {
            envVars.putAll(overrideEnvVars);
            overrideEnvVars = null;
        }
        environment.startEnvironmentComponents();

        winHandler.start();
        envVars.clear();
        graphicsDriver = null;
        dxwrapperConfig = null;
        graphicsDriverConfig = null;
        audioDriver = null;
        audioDriverConfig = null;
        wincomponents = null;
    }

    private void setupUI() {
        FrameLayout rootView = findViewById(R.id.FLXServerDisplay);
        xServerView = new XServerView(this, xServer);
        final GLRenderer renderer = xServerView.getRenderer();
        renderer.setCursorVisible(false);
        renderer.setCursorColor(preferences.getInt("cursor_color", 0xffffff));
        renderer.setCursorScale(preferences.getFloat("cursor_scale", 1.0f));
        renderer.setForceWindowsFullscreen(shortcut != null && shortcut.getExtra("forceFullscreen", "0").equals("1"));

        xServer.setRenderer(renderer);
        rootView.addView(xServerView);

        globalCursorSpeed = preferences.getFloat("cursor_speed", 1.0f);
        capturePointerOnExternalMouse = preferences.getBoolean("capture_pointer_on_external_mouse", true);
        touchpadView = new TouchpadView(this, xServer, capturePointerOnExternalMouse);
        touchpadView.setSensitivity(globalCursorSpeed);
        touchpadView.setMoveCursorToTouchpoint(preferences.getBoolean("move_cursor_to_touchpoint", false));
        touchpadView.setDirectTouch(true); // AnyPlay: tap where you want to click, no mouse cursor
        touchpadView.setFourFingersTapCallback(() -> {
            if (!drawerLayout.isDrawerOpen(GravityCompat.START)) drawerLayout.openDrawer(GravityCompat.START);
        });
        rootView.addView(touchpadView);

        inputControlsView = new InputControlsView(this);
        inputControlsView.setOverlayOpacity(preferences.getFloat("overlay_opacity", InputControlsView.DEFAULT_OVERLAY_OPACITY));
        inputControlsView.setTouchpadView(touchpadView);
        if (capturePointerOnExternalMouse) {
            inputControlsView.setOnCapturedPointerListener((view, event) ->
                touchpadView.isEnabled() && touchpadView.onCapturedPointer(view, event));
        }
        inputControlsView.setXServer(xServer);
        inputControlsView.setVisibility(View.GONE);
        rootView.addView(inputControlsView);

        if (container != null && container.getHUDMode() != FrameRating.Mode.DISABLED.ordinal()) {
            frameRating = new FrameRating(this);
            frameRating.setMode(FrameRating.Mode.values()[container.getHUDMode()]);
            frameRating.setVisibility(View.GONE);
            rootView.addView(frameRating);
        }

        if (shortcut != null) {
            String controlsProfile = shortcut.getExtra("controlsProfile");
            if (!controlsProfile.isEmpty()) {
                ControlsProfile profile = inputControlsManager.getProfile(Integer.parseInt(controlsProfile));
                if (profile != null) showInputControls(profile);
            }
        }

        // AnyPlay overlay: the same gamepad / keyboard / edit toolbar as in the main app.
        // It is added last, so it sits on top of the touch layer; touches on empty space fall through to the game.
        String gameKey = getIntent().getStringExtra("game_key");
        if (gameKey == null || gameKey.isEmpty()) gameKey = getIntent().getStringExtra("exec_path");
        if (gameKey == null) gameKey = "default";
        JsBridge keyBridge = new JsBridge((down, keyCode, metaState) -> sendVirtualKey(down, keyCode, metaState));
        overlayController = new OverlayController(this, rootView, keyBridge, gameKey, () -> kotlin.Unit.INSTANCE, false);

        if (MainActivity.DEBUG_MODE) rootView.addView(AppUtils.createDebugMsgTextView(this));
        AppUtils.observeSoftKeyboardVisibility(drawerLayout, renderer::setScreenOffsetYRelativeToCursor);
    }

    private void showInputControlsDialog() {
        final ContentDialog dialog = new ContentDialog(this, R.layout.input_controls_dialog);
        dialog.setTitle(R.string.input_controls);
        dialog.setIcon(R.drawable.icon_input_controls);

        final Spinner sProfile = dialog.findViewById(R.id.SProfile);
        Runnable loadProfileSpinner = () -> {
            ArrayList<ControlsProfile> profiles = inputControlsManager.getProfiles(true);
            ArrayList<String> profileItems = new ArrayList<>();
            int selectedPosition = 0;
            profileItems.add("-- "+getString(R.string.disabled)+" --");
            for (int i = 0; i < profiles.size(); i++) {
                ControlsProfile profile = profiles.get(i);
                if (profile == inputControlsView.getProfile()) selectedPosition = i + 1;
                profileItems.add(profile.getName());
            }

            sProfile.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, profileItems));
            sProfile.setSelection(selectedPosition);
        };
        loadProfileSpinner.run();

        final CheckBox cbRelativeMouseMovement = dialog.findViewById(R.id.CBRelativeMouseMovement);
        cbRelativeMouseMovement.setChecked(xServer.isRelativeMouseMovement());

        final CheckBox cbShowTouchscreenControls = dialog.findViewById(R.id.CBShowTouchscreenControls);
        cbShowTouchscreenControls.setChecked(inputControlsView.isShowTouchscreenControls());

        dialog.findViewById(R.id.BTSettings).setOnClickListener((v) -> {
            int position = sProfile.getSelectedItemPosition();
            Intent intent = new Intent(this, MainActivity.class);
            intent.putExtra("edit_input_controls", true);
            intent.putExtra("selected_profile_id", position > 0 ? inputControlsManager.getProfiles().get(position - 1).id : 0);
            editInputControlsCallback = () -> {
                hideInputControls();
                inputControlsManager.loadProfiles(true);
                loadProfileSpinner.run();
            };
            startActivityForResult(intent, MainActivity.EDIT_INPUT_CONTROLS_REQUEST_CODE);
        });

        dialog.setOnConfirmCallback(() -> {
            xServer.setRelativeMouseMovement(cbRelativeMouseMovement.isChecked());
            inputControlsView.setShowTouchscreenControls(cbShowTouchscreenControls.isChecked());
            int position = sProfile.getSelectedItemPosition();
            if (position > 0) {
                showInputControls(inputControlsManager.getProfiles().get(position - 1));
            }
            else hideInputControls();
        });

        dialog.show();
    }

    private void showInputControls(ControlsProfile profile) {
        inputControlsView.setVisibility(View.VISIBLE);
        inputControlsView.requestFocus();
        inputControlsView.setProfile(profile);

        touchpadView.setSensitivity(profile.getCursorSpeed() * globalCursorSpeed);
        touchpadView.setPointerButtonRightEnabled(false);

        touchpadView.setEnabled(!profile.isDisableMouseInput());
        updateCursorVisibility();

        inputControlsView.invalidate();
    }

    private void hideInputControls() {
        inputControlsView.setShowTouchscreenControls(true);
        inputControlsView.setVisibility(View.GONE);
        inputControlsView.setProfile(null);

        touchpadView.setSensitivity(globalCursorSpeed);
        touchpadView.setPointerButtonLeftEnabled(true);
        touchpadView.setPointerButtonRightEnabled(true);

        touchpadView.setEnabled(true);
        updateCursorVisibility();

        inputControlsView.invalidate();
    }

    private void updateCursorVisibility() {
        ControlsProfile profile = inputControlsView.getProfile();
        boolean showCursor = !touchpadView.isDirectTouch() && (profile == null || profile.isCursorVisible());
        xServerView.getRenderer().setCursorVisible(showCursor);
    }

    private void extractGraphicsDriverFiles() {
        envVars.put("vblank_mode", "0");

        String cacheId = "";
        if (graphicsDriver[0].equals(GraphicsDrivers.TURNIP)) {
            cacheId += graphicsDriver[0]+"-"+graphicsDriverConfig[0].get("version", DefaultVersion.TURNIP);
        }
        else cacheId += graphicsDriver[0]+"-"+DefaultVersion.valueOf(graphicsDriver[0]);
        cacheId += "-"+graphicsDriver[1]+"-"+DefaultVersion.valueOf(graphicsDriver[1]);

        String currentGraphicsDriver = preferences.getString("current_graphics_driver", "");
        boolean changed = !cacheId.equals(currentGraphicsDriver);
        File rootDir = rootFS.getRootDir();
        File libDir = rootFS.getLibDir();

        if (changed) {
            FileUtils.delete(new File(libDir, "libvulkan_freedreno.so"));
            FileUtils.delete(new File(libDir, "libvulkan_vortek.so"));
            FileUtils.delete(new File(libDir, "libGL.so.1.7.0"));

            File vulkanICDDir = new File(rootDir, "/usr/share/vulkan/icd.d");
            FileUtils.delete(vulkanICDDir);
            vulkanICDDir.mkdirs();

            preferences.edit().putString("current_graphics_driver", cacheId).apply();
        }

        if (graphicsDriver[0].equals(GraphicsDrivers.TURNIP)) {
            TurnipConfigDialog.setEnvVars(this, graphicsDriverConfig[0], envVars);

            if (changed) {
                String version = graphicsDriverConfig[0].get("version", DefaultVersion.TURNIP);
                GeneralComponents.extractFile(GeneralComponents.Type.TURNIP, this, version, DefaultVersion.TURNIP);
            }
        }
        else if (graphicsDriver[0].equals(GraphicsDrivers.VORTEK) && (changed || MainActivity.DEBUG_MODE)) {
            TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "graphics_driver/vortek-" + DefaultVersion.VORTEK + ".tzst", rootDir);
        }

        switch (graphicsDriver[1]) {
            case GraphicsDrivers.ZINK:
                envVars.put("GALLIUM_DRIVER", "zink");
                envVars.put("ZINK_CONTEXT_THREADED", "1");
                if (graphicsDriver[0].equals(GraphicsDrivers.VORTEK)) envVars.put("MESA_GL_VERSION_OVERRIDE", "3.3");

                if (changed) TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "graphics_driver/zink-"+DefaultVersion.ZINK+".tzst", rootDir);
                break;
            case GraphicsDrivers.VIRGL:
                envVars.put("GALLIUM_DRIVER", "virpipe");
                envVars.put("VIRGL_NO_READBACK", "true");
                envVars.put("VIRGL_SERVER_PATH", rootDir+UnixSocketConfig.VIRGL_SERVER_PATH);
                VirGLConfigDialog.setEnvVars(graphicsDriverConfig[1], envVars);

                if (changed) TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "graphics_driver/virgl-"+DefaultVersion.VIRGL+".tzst", rootDir);
                break;
            case GraphicsDrivers.GLADIO:
                envVars.put("GLADIO_NO_ERROR", "1");

                if (changed || MainActivity.DEBUG_MODE) TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "graphics_driver/gladio-"+DefaultVersion.GLADIO+".tzst", rootDir);
                break;
        }
    }

    private void showTouchpadHelpDialog() {
        ContentDialog dialog = new ContentDialog(this, R.layout.touchpad_help_dialog);
        dialog.setTitle(R.string.touchpad_help);
        dialog.setIcon(R.drawable.icon_help);
        dialog.findViewById(R.id.BTCancel).setVisibility(View.GONE);
        dialog.show();
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        return !winHandler.onGenericMotionEvent(event) && !touchpadView.onExternalMouseEvent(event) && super.dispatchGenericMotionEvent(event);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        return (!inputControlsView.onKeyEvent(event) && !winHandler.onKeyEvent(event) && xServer.keyboard.onKeyEvent(event)) ||
               (!ExternalController.isGameController(event.getDevice()) && super.dispatchKeyEvent(event));
    }

    public InputControlsView getInputControlsView() {
        return inputControlsView;
    }

    private boolean extractDXWrapperFiles() {
        String cacheId = "";
        if (dxwrapper.equals(DXWrappers.DXVK)) {
            DXVKConfigDialog.setEnvVars(this, dxwrapperConfig[0], envVars);
            WineD3DConfigDialog.setEnvVars(new KeyValueSet(), envVars);
            cacheId += dxwrapper+"-"+dxwrapperConfig[0].get("version", DefaultVersion.DXVK(graphicsDriver[0]));
        }
        else if (dxwrapper.equals(DXWrappers.WINED3D)) {
            WineD3DConfigDialog.setEnvVars(dxwrapperConfig[0], envVars);
            cacheId += dxwrapper+"-"+dxwrapperConfig[0].get("version", DefaultVersion.WINED3D);
        }

        String ddrawWrapper = dxwrapperConfig[0].get("ddrawWrapper", DXWrappers.WINED3D);
        cacheId += "-"+DXWrappers.VKD3D+"-"+dxwrapperConfig[1].get("version", DefaultVersion.VKD3D)+"-"+ddrawWrapper;
        boolean changed = !cacheId.equals(container.getExtra("dxwrapper"));
        VKD3DConfigDialog.setEnvVars(dxwrapperConfig[1], envVars);

        if (ddrawWrapper.equals(DXWrappers.CNC_DDRAW)) envVars.put("CNC_DDRAW_CONFIG_FILE", "C:\\ProgramData\\cnc-ddraw\\ddraw.ini");

        if (!changed) return false;
        container.putExtra("dxwrapper", cacheId);

        File rootDir = rootFS.getRootDir();
        File windowsDir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows");

        if (dxwrapper.equals(DXWrappers.WINED3D)) {
            String version = dxwrapperConfig[0].get("version", DefaultVersion.WINED3D);
            if (version.equals(WineInfo.MAIN_WINE_VERSION)) {
                final String[] dlls = {"d3d8.dll", "d3d9.dll", "d3d10.dll", "d3d10_1.dll", "d3d10core.dll", "d3d11.dll", "d3d12.dll", "d3d12core.dll", "dxgi.dll", "ddraw.dll", "wined3d.dll"};
                restoreBuiltinDllFiles(dlls);
            }
            else GeneralComponents.extractFile(GeneralComponents.Type.WINED3D, this, version, DefaultVersion.WINED3D);
        }
        else if (dxwrapper.equals(DXWrappers.DXVK)) {
            final boolean[] hasD3D8DllFile = {false};
            final boolean[] hasD3D10DllFile = {false};

            GeneralComponents.extractFile(GeneralComponents.Type.DXVK, this, dxwrapperConfig[0].get("version"), DefaultVersion.DXVK(graphicsDriver[0]), (destination, size) -> {
                String name = destination.getName();
                if (name.equals("d3d10.dll")) {
                    hasD3D10DllFile[0] = true;
                }
                else if (name.equals("d3d8.dll")) {
                    hasD3D8DllFile[0] = true;
                }
                return destination;
            });

            if (!hasD3D8DllFile[0]) {
                TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "dxwrapper/d8vk-"+DefaultVersion.D8VK+".tzst", windowsDir);
            }
            if (!hasD3D10DllFile[0]) restoreBuiltinDllFiles("d3d10.dll", "d3d10_1.dll");
        }

        GeneralComponents.extractFile(GeneralComponents.Type.VKD3D, this, dxwrapperConfig[1].get("version"), DefaultVersion.VKD3D);

        File containerSysWoW64Dir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows/syswow64");
        FileUtils.delete(new File(containerSysWoW64Dir, "ddraw_.dll"));

        switch (ddrawWrapper) {
            case DXWrappers.CNC_DDRAW:
                final String assetDir = "dxwrapper/cnc-ddraw-"+DefaultVersion.CNC_DDRAW;
                File configFile = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/ProgramData/cnc-ddraw/ddraw.ini");
                if (!configFile.isFile()) FileUtils.copy(this, assetDir+"/ddraw.ini", configFile);
                File shadersDir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/ProgramData/cnc-ddraw/Shaders");
                FileUtils.delete(shadersDir);
                FileUtils.copy(this, assetDir+"/Shaders", shadersDir);
                TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, assetDir+"/ddraw.tzst", windowsDir);
                break;
            case DXWrappers.D7VK:
                restoreBuiltinDllFiles("ddraw.dll");
                (new File(containerSysWoW64Dir, "ddraw.dll")).renameTo(new File(containerSysWoW64Dir, "ddraw_.dll"));
                TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "dxwrapper/d7vk-"+DefaultVersion.D7VK+".tzst", windowsDir);
                break;
            default:
                restoreBuiltinDllFiles("ddraw.dll");
                break;
        }
        return true;
    }

    private void extractWinComponentFiles() {
        File rootDir = rootFS.getRootDir();
        File windowsDir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows");
        File systemRegFile = new File(rootDir, RootFS.WINEPREFIX+"/system.reg");

        try {
            JSONObject wincomponentsJSONObject = new JSONObject(FileUtils.readString(this, "wincomponents/wincomponents.json"));
            Iterator<String[]> oldWinComponentsIter = new KeyValueSet(container.getExtra("wincomponents", Container.FALLBACK_WINCOMPONENTS)).iterator();
            ArrayList<String> builtinDlls = new ArrayList<>();

            for (String[] wincomponent : new KeyValueSet(wincomponents)) {
                if (wincomponent[1].equals(oldWinComponentsIter.next()[1])) continue;
                String identifier = wincomponent[0];
                boolean useNative = wincomponent[1].equals("1");

                if (useNative) {
                    TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "wincomponents/"+identifier+".tzst", windowsDir);
                }
                else {
                    JSONObject wincomponentJSONObject = wincomponentsJSONObject.getJSONObject(identifier);
                    if (wincomponentJSONObject.getBoolean("restoreBuiltinDlls")) {
                        JSONArray dlnames = wincomponentJSONObject.getJSONArray("dlnames");
                        for (int i = 0; i < dlnames.length(); i++) {
                            String dlname = dlnames.getString(i);
                            builtinDlls.add(!dlname.endsWith(".exe") ? dlname+".dll" : dlname);
                        }
                    }
                    else {
                        TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "wincomponents/"+identifier+".tzst", windowsDir, (destination, size) -> {
                            String name = destination.getName();
                            if (name.endsWith(".dll") || name.endsWith(".manifest") || name.endsWith("_deadbeef")) FileUtils.delete(destination);
                            return null;
                        });
                    }
                }

                WineUtils.setWinComponentRegistryKeys(systemRegFile, identifier, useNative);
            }

            if (!builtinDlls.isEmpty()) restoreBuiltinDllFiles(builtinDlls.toArray(new String[0]));
            WineUtils.overrideWinComponentDlls(this, container, wincomponents);
        }
        catch (JSONException e) {}
    }

    private void restoreBuiltinDllFiles(final String... dlls) {
        File rootDir = rootFS.getRootDir();
        File wineDir = new File(rootDir, rootFS.getWinePath());
        File wineSystem32Dir = new File(wineDir, "/lib/wine/x86_64-windows");
        File wineSysWoW64Dir = new File(wineDir, "/lib/wine/i386-windows");
        File containerSystem32Dir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows/system32");
        File containerSysWoW64Dir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows/syswow64");;

        for (String dll : dlls) {
            FileUtils.copy(new File(wineSysWoW64Dir, dll), new File(containerSysWoW64Dir, dll));
            FileUtils.copy(new File(wineSystem32Dir, dll), new File(containerSystem32Dir, dll));
        }
    }

    private boolean isGenerateWineprefix() {
        return getIntent().getBooleanExtra("generate_wineprefix", false);
    }

    private String getCjkLocaleForExecPath() {
        String path = shortcut != null ? shortcut.path : getIntent().getStringExtra("exec_path");
        if (path == null) return null;

        boolean han = false;
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (c < 128) continue;
            if ((c >= 0x3040 && c <= 0x30FF) || (c >= 0xFF66 && c <= 0xFF9F)) return "ja_JP.UTF-8"; // Hiragana, Katakana
            if ((c >= 0xAC00 && c <= 0xD7AF) || (c >= 0x1100 && c <= 0x11FF)) return "ko_KR.UTF-8";  // Hangul
            if (c >= 0x4E00 && c <= 0x9FFF) han = true;                                              // Kanji / Hanzi
        }
        return han ? "ja_JP.UTF-8" : null;
    }

    private String getWineStartCommand() {
        String cmdArgs = "";
        String execPath = null;
        String execArgs = "";

        if (shortcut != null) {
            execArgs = shortcut.getExtra("execArgs");
            execArgs = !execArgs.isEmpty() ? " "+execArgs : "";

            if (shortcut.isLinkPath()) {
                cmdArgs = "\""+shortcut.path+"\""+execArgs;
            }
            else execPath = shortcut.path;
        }
        else {
            Intent intent = getIntent();
            if (intent.hasExtra("exec_path")) {
                execPath = WineUtils.unixToDOSPath(intent.getStringExtra("exec_path"), container);
                String extraArgs = intent.getStringExtra("exec_args");
                if (extraArgs != null && !extraArgs.trim().isEmpty()) execArgs = " "+extraArgs.trim();

                if (execPath.endsWith(".lnk")) {
                    cmdArgs = "\""+execPath+"\"";
                    execPath = null;
                }
            }
        }

        if (execPath != null) {
            String execDir = FileUtils.getDirname(execPath);
            String filename = FileUtils.getName(execPath);
            int dotIndex, spaceIndex;
            if ((dotIndex = filename.lastIndexOf(".")) != -1 && (spaceIndex = filename.indexOf(" ", dotIndex)) != -1) {
                execArgs = filename.substring(spaceIndex+1)+execArgs;
                filename = filename.substring(0, spaceIndex);
            }
            cmdArgs = "/dir "+StringUtils.escapeDOSPath(execDir)+" \""+filename+"\""+execArgs;
        }

        if (cmdArgs.isEmpty()) cmdArgs = "/dir C:\\windows \"wfm.exe\"";

        if (overrideEnvVars != null && overrideEnvVars.has("EXTRA_EXEC_ARGS")) {
            cmdArgs += " "+overrideEnvVars.get("EXTRA_EXEC_ARGS");
            overrideEnvVars.remove("EXTRA_EXEC_ARGS");
        }
        return "C:\\windows\\winhandler.exe "+cmdArgs;
    }

    public XServer getXServer() {
        return xServer;
    }

    public WinHandler getWinHandler() {
        return winHandler;
    }

    public XServerView getXServerView() {
        return xServerView;
    }

    public Container getContainer() {
        return container;
    }

    public RootFS getRootFs() {
        return rootFS;
    }

    public EnvVars getOverrideEnvVars() {
        if (overrideEnvVars == null) overrideEnvVars = new EnvVars();
        return overrideEnvVars;
    }

    public String getDXWrapper() {
        return dxwrapper;
    }

    public void setDXWrapper(String dxwrapper) {
        this.dxwrapper = dxwrapper;
    }

    public ScreenInfo getScreenInfo() {
        return screenInfo;
    }

    public void setScreenInfo(ScreenInfo screenInfo) {
        this.screenInfo = screenInfo;
    }

    private ScreenInfo resolveScreenInfo(String value) {
        if (!value.equals("native")) return new ScreenInfo(value);

        int width = AppUtils.getScreenWidth();
        int height = AppUtils.getScreenHeight();
        return new ScreenInfo(width - (width % 2), height - (height % 2));
    }

    public String getWinComponents() {
        return wincomponents;
    }

    public void setWinComponents(String wincomponents) {
        this.wincomponents = wincomponents;
    }

    public DebugDialog getDebugDialog() {
        return debugDialog;
    }

    public String getScreenEffectProfile() {
        return screenEffectProfile;
    }

    public void setScreenEffectProfile(String screenEffectProfile) {
        this.screenEffectProfile = screenEffectProfile;
    }

    private void changeWineAudioDriver() {
        if (!audioDriver.equals(container.getExtra("audioDriver"))) {
            File rootDir = rootFS.getRootDir();
            File userRegFile = new File(rootDir, RootFS.WINEPREFIX+"/user.reg");
            try (WineRegistryEditor registryEditor = new WineRegistryEditor(userRegFile)) {
                if (audioDriver.equals(AudioDrivers.ALSA)) {
                    registryEditor.setStringValue("Software\\Wine\\Drivers", "Audio", "alsa");
                }
                else if (audioDriver.equals(AudioDrivers.PULSEAUDIO)) {
                    registryEditor.setStringValue("Software\\Wine\\Drivers", "Audio", "pulse");
                }
            }
            container.putExtra("audioDriver", audioDriver);
            container.saveData();
        }
    }

    private void applyGeneralPatches(Container container) {
        File rootDir = rootFS.getRootDir();
        FileUtils.delete(new File(rootDir, "/opt/apps"));
        TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "rootfs_patches.tzst", rootDir);
        TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "pulseaudio.tzst", new File(getFilesDir(), "pulseaudio"));
        WineUtils.applySystemTweaks(this, wineInfo);
        container.putExtra("dxwrapper", null);
        container.putExtra("desktopTheme", null);
        SettingsFragment.resetPreferenceVersions(this);
    }

    public void changeFrameRatingVisibility(Window window, boolean visible) {
        if (frameRating == null) return;
        if (visible) {
            if (window.id == frameRatingWindowId) return;
            Window child = window.getChildAt(0);
            boolean viewable = window.attributes.isMapped() && window.getWidth() >= ScreenInfo.MIN_WIDTH && window.getHeight() >= ScreenInfo.MIN_HEIGHT;
            Window frameRatingWindow = null;
            if (viewable && (window.isSurface() || (child != null && child.isSurface()))) {
                frameRatingWindow = window.isSurface() ? window : child;
            }
            else if (window.isSurface() && !window.isApplicationWindow()) {
                Window parent = window.getParent();
                if (parent != null && parent.isApplicationWindow() && !parent.isSurface()) frameRatingWindow = window;
            }

            if (frameRatingWindow != null) {
                if (frameRating.getMode() == FrameRating.Mode.FULL) {
                    Property gpuInfo = frameRatingWindow.getProperty(Atom._NET_WM_GPU_INFO);
                    frameRating.setGPUInfo(gpuInfo != null ? new String(gpuInfo.data.array()) : "N/A");
                }
                frameRatingWindowId = frameRatingWindow.id;
                frameRating.reset();
            }
        }
        else if (window.id == frameRatingWindowId) {
            frameRatingWindowId = -1;
            runOnUiThread(() -> frameRating.setVisibility(View.GONE));
        }
    }

    public boolean verifyUserRegistry() {
        File userRegFile = new File(rootFS.getRootDir(), RootFS.WINEPREFIX+"/user.reg");
        String lastModified = String.valueOf(userRegFile.lastModified());

        if (!lastModified.equals(container.getExtra("userRegLastModified"))) {
            try (WineRegistryEditor registryEditor = new WineRegistryEditor(userRegFile)) {
                registryEditor.removeKey("Software\\Wow6432Node\\Wine", true);
            }

            container.putExtra("userRegLastModified", lastModified);
            return true;
        }
        else return false;
    }
}
