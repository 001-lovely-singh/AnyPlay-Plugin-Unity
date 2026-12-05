package com.winlator;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.widget.Toast;

/**
 * Restarts the game from a second process (declared with android:process=":restart" in the manifest).
 * The game's own process ends with Runtime.exit(), so it can't start anything after that; this one
 * kills it, then opens the original launch Intent again.
 */
public class RestartActivity extends Activity {
    public static final String EXTRA_PID = "restart_pid";
    public static final String EXTRA_TARGET = "restart_target";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        int pid = getIntent().getIntExtra(EXTRA_PID, -1);
        Intent target = getIntent().getParcelableExtra(EXTRA_TARGET);

        // Shown from here, not from the game's process: that one is already ending.
        Toast.makeText(getApplicationContext(), "Adjusting the graphics for this game, restarting...", Toast.LENGTH_LONG).show();

        if (pid > 0 && pid != Process.myPid()) Process.killProcess(pid);
        if (target != null) {
            target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(target);
        }
        finish();
        // Stay alive a moment so the message can be shown, then end this helper process.
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                Runtime.getRuntime().exit(0);
            }
        }, 3000);
    }
}
