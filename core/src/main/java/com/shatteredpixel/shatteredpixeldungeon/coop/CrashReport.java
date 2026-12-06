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
package com.shatteredpixel.shatteredpixeldungeon.coop;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.Net;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.watabou.noosa.Game;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/**
 * Keeps a report when the game crashes, so that a crash on a phone can be shared afterwards
 * (e.g. through a messenger). The report also contains the last errors which were caught
 * before, they often explain the crash.
 */
public class CrashReport {

	private static final String FILE = "crash_report.txt";
	private static final int RECENT = 10;

	private static final ArrayDeque<String> recent = new ArrayDeque<>();

	//called once when the game starts
	public static void install(){
		final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
		Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
			@Override
			public void uncaughtException( Thread t, Throwable e ) {
				try {
					String report = write(t, e);
					//straight into a messenger, so the report isn't lost if the game isn't started again
					if (Game.platform != null && Game.platform.shareFileNow("spd-koop-absturz.txt", "text/plain",
							report.getBytes(java.nio.charset.StandardCharsets.UTF_8), Messages.get(CrashReport.class, "share_text"))){
						//a moment for the system to open the dialog before the app ends
						Thread.sleep(300);
					}
				} catch (Throwable ignored){
					//the report must never hide the original crash
				}
				if (previous != null) previous.uncaughtException(t, e);
			}
		});
	}

	//an error which the game caught and survived
	public static synchronized void noteCaught( Throwable e ){
		recent.addLast(new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date()) + " " + stackTrace(e));
		while (recent.size() > RECENT) recent.removeFirst();
	}

	private static String stackTrace( Throwable e ){
		StringWriter sw = new StringWriter();
		PrintWriter pw = new PrintWriter(sw);
		e.printStackTrace(pw);
		pw.flush();
		return sw.toString();
	}

	private static synchronized String write( Thread t, Throwable e ){
		StringBuilder sb = new StringBuilder();
		sb.append("Pixel Dungeon COOP crash report\n");
		sb.append("Version: ").append(Game.version).append(" (").append(Game.versionCode).append(")\n");
		sb.append("Time: ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new Date())).append('\n');
		sb.append("Device: ").append(System.getProperty("os.name")).append(' ').append(System.getProperty("os.version")).append('\n');
		sb.append("Online: ").append(Net.mode).append(", depth ").append(Dungeon.depth)
				.append(", heroes ").append(Party.size()).append('\n');
		sb.append("Thread: ").append(t.getName()).append("\n\n");
		sb.append(stackTrace(e));
		if (!recent.isEmpty()){
			sb.append("\nErrors caught before the crash:\n");
			for (String s : recent) sb.append('\n').append(s);
		}
		//what happened before, network and game log
		DebugLog.error(e);
		sb.append("\n\n").append(DebugLog.text());
		FileHandle f = Gdx.files.local(FILE);
		f.writeString(sb.toString(), false, "UTF-8");
		DebugLog.save();
		return sb.toString();
	}

	//the report of the last crash, it is only handed out once
	public static String takePending(){
		try {
			FileHandle f = Gdx.files.local(FILE);
			if (!f.exists()) return null;
			String text = f.readString("UTF-8");
			f.delete();
			return text;
		} catch (Exception e){
			return null;
		}
	}
}
