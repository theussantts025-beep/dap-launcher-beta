package br.daplauncher;

import android.app.Activity;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

/** Used on Android 13 and later to handle Back without finishing the home activity. */
final class SystemBack {
    private final OnBackInvokedDispatcher dispatcher;
    private final OnBackInvokedCallback callback;
    private boolean registered;

    SystemBack(Activity activity, Runnable back) {
        dispatcher = activity.getOnBackInvokedDispatcher();
        callback = back::run;
    }

    void update(boolean intercept) {
        if (intercept == registered) return;
        if (intercept) dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
        else dispatcher.unregisterOnBackInvokedCallback(callback);
        registered = intercept;
    }
}
