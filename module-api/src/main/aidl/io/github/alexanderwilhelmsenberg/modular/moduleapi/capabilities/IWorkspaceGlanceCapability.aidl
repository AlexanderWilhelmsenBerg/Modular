package io.github.alexanderwilhelmsenberg.modular.moduleapi.capabilities;

import android.app.PendingIntent;

interface IWorkspaceGlanceCapability {
    String getSnapshot();
    PendingIntent performAction(String actionToken);
}
