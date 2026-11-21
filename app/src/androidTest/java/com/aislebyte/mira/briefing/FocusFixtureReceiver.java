package com.aislebyte.mira.briefing;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.service.notification.StatusBarNotification;

/** Standalone Android-test APK component. Its sender must hold the DUMP permission. */
public final class FocusFixtureReceiver extends BroadcastReceiver {
    static final int OK = 701;
    static final int ABSENT = 702;
    static final int FIRST = 703;
    static final int EXCLUDED = 704;
    static final int SECOND = 705;
    static final String TITLE = "MiraFocusFixture";
    private static final String CHANNEL = "mira-focus-fixture-v1";
    private static final int ID = 8071;

    @Override public void onReceive(Context context, Intent intent) {
        String tag = intent.getStringExtra("tag");
        String operation = intent.getStringExtra("operation");
        if (tag == null || !tag.matches("focus_fixture_[0-9]{1,20}") || operation == null) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        switch (operation) {
            case "permission":
                boolean granted = Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(
                        Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
                setResultCode(granted ? OK : ABSENT);
                return;
            case "channel":
                setResultCode(manager.getNotificationChannel(CHANNEL) == null ? ABSENT : OK);
                return;
            case "remove_channel":
                manager.deleteNotificationChannel(CHANNEL);
                break;
            case "status":
                setResultCode(status(manager, tag));
                return;
            case "cancel":
                manager.cancel(tag, ID);
                break;
            case "first": case "excluded": case "second":
                manager.createNotificationChannel(new NotificationChannel(
                        CHANNEL, "MIRA synthetic briefing test", NotificationManager.IMPORTANCE_LOW));
                manager.notify(tag, ID, new Notification.Builder(context, CHANNEL)
                        .setSmallIcon(android.R.drawable.ic_dialog_info)
                        .setContentTitle(TITLE)
                        .setContentText(body(operation))
                        .setOnlyAlertOnce(true)
                        .setLocalOnly(true)
                        .setTimeoutAfter(120_000)
                        .build());
                break;
            default: return;
        }
        setResultCode(OK);
    }

    static String body(String operation) {
        switch (operation) {
            case "first": return "SyntheticFirst";
            case "excluded": return "SyntheticExcluded";
            case "second": return "SyntheticSecond";
            default: throw new IllegalArgumentException();
        }
    }

    private static int status(NotificationManager manager, String tag) {
        for (StatusBarNotification note : manager.getActiveNotifications()) {
            if (note.getId() != ID || !tag.equals(note.getTag())) continue;
            CharSequence text = note.getNotification().extras.getCharSequence(Notification.EXTRA_TEXT, "");
            if (body("first").contentEquals(text)) return FIRST;
            if (body("excluded").contentEquals(text)) return EXCLUDED;
            if (body("second").contentEquals(text)) return SECOND;
        }
        return ABSENT;
    }
}
