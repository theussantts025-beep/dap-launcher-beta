package br.daplauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Toast;

/** Keeps the setup flow in a separate task from the system home activity. */
public final class HomeSetupActivity extends Activity {
    private static final int REQUEST_ROLE = 1;
    private boolean waiting;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        waiting = state != null && state.getBoolean("waiting");
        if (waiting) return;
        if (isHome(this)) { openHome(); return; }
        new AlertDialog.Builder(this).setTitle("Usar DAP como tela inicial?")
                .setMessage("Selecione LaunchDAP no Android para usar o gesto Início.")
                .setNegativeButton("Cancelar", (d, w) -> finish())
                .setPositiveButton("Escolher", (d, w) -> requestHome())
                .setOnCancelListener(d -> finish()).show();
    }

    static boolean isHome(Activity activity) {
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager roles = activity.getSystemService(RoleManager.class);
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME))
                return roles.isRoleHeld(RoleManager.ROLE_HOME);
        }
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo resolved = activity.getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        return resolved != null && resolved.activityInfo != null &&
                activity.getPackageName().equals(resolved.activityInfo.packageName);
    }

    private void requestHome() {
        waiting = true;
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager roles = getSystemService(RoleManager.class);
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME)) {
                try { startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), REQUEST_ROLE); return; }
                catch (ActivityNotFoundException | IllegalStateException ignored) { }
            }
        }
        try { startActivityForResult(new Intent(Settings.ACTION_HOME_SETTINGS), REQUEST_ROLE); }
        catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Seleção de início indisponível.", Toast.LENGTH_LONG).show(); finish();
        }
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out); out.putBoolean("waiting", waiting);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == REQUEST_ROLE) {
            waiting = false;
            if (isHome(this)) openHome(); else finish();
        }
    }

    private void openHome() {
        startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
        finish();
    }
}
