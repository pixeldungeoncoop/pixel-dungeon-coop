/*
 * Pixel Dungeon
 * Copyright (C) 2012-2015 Oleg Dolya
 *
 * Shattered Pixel Dungeon
 * Copyright (C) 2014-2026 Evan Debenham
 *
 * SPD Koop
 * Copyright (C) 2026 ceddie
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>
 */
package com.shatteredpixel.shatteredpixeldungeon.android;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/**
 * Runs while an online coop game is connected or connecting. As a foreground service it keeps
 * Android from freezing or ending the game while it is in the background for a moment, e.g. to send
 * an invite or answer through a messenger. The connection itself runs in the game's own threads.
 */
public class CoopService extends Service {

	public static final String EXTRA_TITLE = "title";
	public static final String EXTRA_TEXT  = "text";

	private static final String CHANNEL = "coop_online";
	private static final int NOTIFICATION_ID = 1;

	@Override
	public int onStartCommand( Intent intent, int flags, int startId ) {
		String title = intent != null ? intent.getStringExtra(EXTRA_TITLE) : null;
		String text = intent != null ? intent.getStringExtra(EXTRA_TEXT) : null;
		Notification n = notification(title != null ? title : "Pixel Dungeon COOP", text != null ? text : "");
		try {
			if (Build.VERSION.SDK_INT >= 34) {
				startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
			} else {
				startForeground(NOTIFICATION_ID, n);
			}
		} catch (RuntimeException e) {
			//not allowed right now (e.g. started from the background), the game works without it
			stopSelf();
		}
		//after the game was ended by the system there is no connection to keep
		return START_NOT_STICKY;
	}

	private Notification notification( String title, String text ){
		Intent open = new Intent(this, AndroidLauncher.class);
		open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
		int piFlags = Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0;
		PendingIntent tap = PendingIntent.getActivity(this, 0, open, piFlags);

		Notification.Builder b;
		if (Build.VERSION.SDK_INT >= 26) {
			NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
			if (nm.getNotificationChannel(CHANNEL) == null) {
				NotificationChannel c = new NotificationChannel(CHANNEL, title, NotificationManager.IMPORTANCE_LOW);
				c.setShowBadge(false);
				nm.createNotificationChannel(c);
			}
			b = new Notification.Builder(this, CHANNEL);
		} else {
			b = new Notification.Builder(this);
			b.setPriority(Notification.PRIORITY_LOW);
		}
		b.setSmallIcon(R.mipmap.ic_launcher_monochrome)
				.setContentTitle(title)
				.setContentText(text)
				.setContentIntent(tap)
				.setOngoing(true);
		if (Build.VERSION.SDK_INT >= 31) {
			//shown right away, not only after a few seconds
			b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
		}
		return b.build();
	}

	@Override
	public void onTaskRemoved( Intent rootIntent ) {
		//the game was swiped away: nothing should keep running without it
		stopSelf();
		super.onTaskRemoved(rootIntent);
	}

	@Override
	public IBinder onBind( Intent intent ) {
		return null;
	}
}
