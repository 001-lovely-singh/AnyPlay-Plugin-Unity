package com.winlator;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Process;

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

        if (pid > 0 && pid != Process.myPid()) Process.killProcess(pid);
        if (target != null) {
            target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(target);
        }
        finish();
        Runtime.getRuntime().exit(0);
    }
}
