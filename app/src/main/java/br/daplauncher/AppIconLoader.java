package br.daplauncher;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.WeakHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

final class AppIconLoader {
    private final PackageManager packages;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new LinkedBlockingQueue<>());
    private final HashMap<ComponentName, ArrayList<WeakReference<ImageView>>> pending = new HashMap<>();
    private final WeakHashMap<ImageView, Boolean> views = new WeakHashMap<>();
    private final LruCache<ComponentName, Bitmap> cache;
    private final int size;
    private int generation;

    AppIconLoader(Context context, DeviceProfile profile) {
        packages = context.getPackageManager();
        int densitySize = Math.round(40 * context.getResources().getDisplayMetrics().density);
        size = Math.max(1, Math.min(densitySize, profile.lowMemory ? 72 : 112));
        cache = new LruCache<ComponentName, Bitmap>(profile.iconCacheBytes) {
            @Override protected int sizeOf(ComponentName key, Bitmap value) { return value.getAllocationByteCount(); }
        };
    }

    void bind(ImageView view, ComponentName component, ResolveInfo info) {
        views.put(view,Boolean.TRUE);
        view.setTag(component);
        Bitmap cached = cache.get(component);
        if (cached != null) { view.setImageBitmap(cached); return; }
        view.setImageDrawable(null);
        ArrayList<WeakReference<ImageView>> views = pending.get(component);
        if (views != null) { views.add(new WeakReference<>(view)); return; }
        if (pending.size() >= 48) return;
        views = new ArrayList<>(); views.add(new WeakReference<>(view)); pending.put(component, views);
        final int version = generation;
        worker.execute(() -> {
            Bitmap icon = null;
            try {
                Drawable drawable = info.loadIcon(packages);
                if (drawable != null) {
                    icon = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                    drawable.setBounds(0, 0, size, size);
                    drawable.draw(new Canvas(icon));
                }
            } catch (RuntimeException | OutOfMemoryError ignored) { icon = null; }
            final Bitmap result = icon;
            main.post(() -> {
                if (version != generation) return;
                ArrayList<WeakReference<ImageView>> waiting = pending.remove(component);
                if (result == null) return;
                cache.put(component, result);
                if (waiting != null) for (WeakReference<ImageView> reference : waiting) {
                    ImageView image = reference.get();
                    if (image != null && component.equals(image.getTag())) image.setImageBitmap(result);
                }
            });
        });
    }

    void clear() {
        generation++; pending.clear(); cache.evictAll();
        worker.getQueue().clear();
    }

    void releaseViews() {
        clear();
        for(ImageView view:views.keySet()) view.setImageDrawable(null);
        views.clear();
    }

    void close() { clear(); worker.shutdownNow(); main.removeCallbacksAndMessages(null); }
}
