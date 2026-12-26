package br.daplauncher;

import android.app.ActivityManager;
import android.content.Context;

final class DeviceProfile {
    final boolean lowMemory;
    final int artworkEdge;
    final int encodedImageLimit;
    final int iconCacheBytes;

    DeviceProfile(Context context) {
        ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        if (manager != null) manager.getMemoryInfo(info);
        lowMemory = manager == null || manager.isLowRamDevice() || info.totalMem <= 1536L * 1024 * 1024;
        artworkEdge = lowMemory ? 512 : 768;
        encodedImageLimit = (lowMemory ? 4 : 8) * 1024 * 1024;
        iconCacheBytes = (lowMemory ? 1 : 3) * 1024 * 1024;
    }

    int sampleSize(int width, int height) {
        int sample = 1;
        while (width / sample > artworkEdge || height / sample > artworkEdge) sample *= 2;
        return sample;
    }
}
