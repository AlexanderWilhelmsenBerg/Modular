package io.github.alexanderwilhelmsenberg.modular.moduleapi.capabilities;

import android.app.PendingIntent;
import io.github.alexanderwilhelmsenberg.modular.moduleapi.capabilities.INotificationPreviewObserver;

interface INotificationPreviewCapability {
    String summaries(in String[] packages);
    void observe(in INotificationPreviewObserver observer);
    void unobserve(in INotificationPreviewObserver observer);
    PendingIntent openPreview(in String packageName, in String itemId);
}
