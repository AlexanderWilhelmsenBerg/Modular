package io.github.alexanderwilhelmsenberg.modular.moduleapi.capabilities;

import android.app.PendingIntent;

interface ILauncherSearchCapability {
    String listActions();
    String queryScope(String scopeId, String query, String requestId);
    oneway void cancel(String requestId);
    PendingIntent openAction(String actionId);
}
