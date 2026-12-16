package com.example.gingerbar;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

public class Notifs extends NotificationListenerService {
    static Notifs me;
    @Override public void onListenerConnected() {
        me = this;
        if (BarService.me != null) BarService.me.refresh();
    }
    @Override public void onListenerDisconnected() { me = null; }
    @Override public void onNotificationPosted(StatusBarNotification s) {
        if (BarService.me != null) BarService.me.posted(s);
    }
    @Override public void onNotificationRemoved(StatusBarNotification s) {
        if (BarService.me != null) BarService.me.refresh();
    }
}
