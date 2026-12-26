package br.daplauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.Locale;

final class PlaybackAdjustments {
    interface Listener { boolean apply(float speed, boolean rhythm, int bpm, float intensity); }

    private final Activity activity;
    private final LinearLayout content;
    private final TextView speedLabel, bpmLabel, intensityLabel;
    private final SeekBar speedBar, bpmBar, intensityBar;
    private final CheckBox rhythmToggle;
    private final AlertDialog dialog;
    private final boolean local;
    private float speed, intensity;
    private int bpm;

    static AlertDialog show(Activity activity, float speed, boolean rhythm, int bpm, float intensity,
                            boolean local, boolean speedAvailable, Runnable openLibrary, Listener listener) {
        return new PlaybackAdjustments(activity, speed, rhythm, bpm, intensity, local, speedAvailable, openLibrary, listener).dialog;
    }

    private PlaybackAdjustments(Activity activity, float initialSpeed, boolean rhythm, int initialBpm,
                                float initialIntensity, boolean local, boolean speedAvailable, Runnable openLibrary, Listener listener) {
        this.activity = activity; this.local = local;
        speed = Math.max(.5f, Math.min(2f, initialSpeed));
        bpm = Math.max(40, Math.min(240, initialBpm));
        intensity = Math.max(.1f, Math.min(.8f, initialIntensity));
        content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(8), dp(20), dp(12));

        speedLabel = text(""); content.addView(speedLabel);
        speedBar = bar(30, "Velocidade da reprodução");
        speedBar.setEnabled(speedAvailable);
        content.addView(text(local ? "Velocidade altera a duração da música."
                : speedAvailable ? "Comando enviado ao player ativo. O próprio app precisa aceitar velocidade."
                : "No Android 9, o sistema não oferece comando padrão de velocidade para outros players."));
        rhythmToggle = new CheckBox(activity);
        rhythmToggle.setText("Ativar pulso rítmico"); rhythmToggle.setTextColor(Color.WHITE);
        rhythmToggle.setChecked(local && rhythm); rhythmToggle.setEnabled(local);
        rhythmToggle.setPadding(0, dp(14), 0, 0); content.addView(rhythmToggle);
        content.addView(text(local ? "O pulso modula o volume em batidas por minuto, com controle próprio."
                : "O áudio de outros apps não pode ser alterado pelo launcher. O pulso está disponível na biblioteca local."));
        bpmLabel = text(""); content.addView(bpmLabel);
        bpmBar = bar(40, "Batidas por minuto do pulso");
        intensityLabel = text(""); content.addView(intensityLabel);
        intensityBar = bar(14, "Intensidade do pulso");

        speedBar.setProgress(Math.round((speed * 100 - 50) / 5));
        bpmBar.setProgress(Math.round((bpm - 40) / 5f));
        intensityBar.setProgress(Math.round((intensity * 100 - 10) / 5));
        updateLabels();
        listen(speedBar, value -> { speed = (50 + value * 5) / 100f; updateLabels(); });
        listen(bpmBar, value -> { bpm = 40 + value * 5; updateLabels(); });
        listen(intensityBar, value -> { intensity = (10 + value * 5) / 100f; updateLabels(); });
        rhythmToggle.setOnCheckedChangeListener((button, checked) -> updateLabels());

        ScrollView scroll = new ScrollView(activity); scroll.addView(content);
        dialog = new AlertDialog.Builder(activity).setTitle("Velocidade e ritmo").setView(scroll)
                .setNegativeButton("Cancelar", null).setNeutralButton(local ? "Padrão" : "Biblioteca local", null)
                .setPositiveButton(speedAvailable ? "Aplicar" : "Fechar", null).create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                if (!local) { dialog.dismiss(); openLibrary.run(); return; }
                speed = 1f; bpm = 120; intensity = .35f;
                speedBar.setProgress(10); bpmBar.setProgress(16); intensityBar.setProgress(5);
                rhythmToggle.setChecked(false); updateLabels();
            });
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (!speedAvailable) { dialog.dismiss(); return; }
                if (listener.apply(speed, local && rhythmToggle.isChecked(), bpm, intensity)) dialog.dismiss();
            });
        });
        dialog.show();
    }

    private interface Change { void update(int value); }
    private void listen(SeekBar bar, Change change) {
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int value, boolean user) { if (user) change.update(value); }
            public void onStartTrackingTouch(SeekBar b) { }
            public void onStopTrackingTouch(SeekBar b) { }
        });
    }
    private void updateLabels() {
        speedLabel.setText(String.format(new Locale("pt", "BR"), "Velocidade  %.2f×", speed));
        bpmLabel.setText("Pulso  " + bpm + " BPM");
        intensityLabel.setText("Intensidade  " + Math.round(intensity * 100) + "%");
        boolean enabled = local && rhythmToggle.isChecked();
        bpmBar.setEnabled(enabled); intensityBar.setEnabled(enabled);
    }
    private SeekBar bar(int max, String description) {
        SeekBar bar = new SeekBar(activity); bar.setMax(max); bar.setContentDescription(description);
        content.addView(bar); return bar;
    }
    private TextView text(String value) {
        TextView view = new TextView(activity); view.setText(value); view.setTextSize(16);
        view.setTextColor(Color.WHITE); view.setGravity(Gravity.START); return view;
    }
    private int dp(float value) { return Math.round(value * activity.getResources().getDisplayMetrics().density); }
}
