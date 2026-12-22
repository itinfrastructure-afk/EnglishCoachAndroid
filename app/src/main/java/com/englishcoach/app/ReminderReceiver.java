package com.englishcoach.app;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;
import java.util.Calendar;

public final class ReminderReceiver extends BroadcastReceiver {
    static final String CHANNEL = "english_coach_daily";
    private static final String PREF = "coach_reminders";
    static final String ACTION = "com.englishcoach.app.REMINDER";

    static void channel(Context c) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "English Coach — Daily practice", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("Daily English practice reminders");
            c.getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
    }
    static PendingIntent alarmIntent(Context c) {
        Intent i = new Intent(c, ReminderReceiver.class).setAction(ACTION);
        return PendingIntent.getBroadcast(c, 100, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    static void configure(Context c, int h, int m, boolean enabled) {
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putInt("hour", h).putInt("minute", m).putBoolean("enabled", enabled).apply();
        if (enabled) schedule(c); else c.getSystemService(AlarmManager.class).cancel(alarmIntent(c));
    }
    static boolean isEnabled(Context c) { return c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean("enabled", false); }
    static void schedule(Context c) {
        android.content.SharedPreferences p = c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        if (!p.getBoolean("enabled", false)) return;
        Calendar now = Calendar.getInstance(), next = Calendar.getInstance();
        next.set(Calendar.HOUR_OF_DAY,p.getInt("hour",20)); next.set(Calendar.MINUTE,p.getInt("minute",0));
        next.set(Calendar.SECOND,0); next.set(Calendar.MILLISECOND,0);
        if (!next.after(now)) next.add(Calendar.DATE,1);
        // Inexact alarms respect Android battery restrictions; they may arrive later than the selected time.
        c.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next.getTimeInMillis(),alarmIntent(c));
    }
    @Override public void onReceive(Context c, Intent i) {
        if (!ACTION.equals(i.getAction())) { schedule(c); return; }
        if (!isEnabled(c)) return;
        channel(c);
        boolean allowed = Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        if (allowed) {
            PendingIntent open = PendingIntent.getActivity(c,101,new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = Build.VERSION.SDK_INT>=26? new Notification.Builder(c,CHANNEL):new Notification.Builder(c);
            b.setSmallIcon(com.englishcoach.app.R.drawable.ic_notification).setContentTitle("English Coach").setContentText("حان وقت ممارسة الإنجليزية. ابدأ درسك اليومي!").setAutoCancel(true).setContentIntent(open);
            c.getSystemService(NotificationManager.class).notify(42,b.build());
        }
        schedule(c);
    }
}
