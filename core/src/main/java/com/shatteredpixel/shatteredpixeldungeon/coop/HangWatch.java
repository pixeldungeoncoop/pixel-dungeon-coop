/*
 * Pixel Dungeon
 * Copyright (C) 2012-2015 Oleg Dolya
 *
 * Shattered Pixel Dungeon
 * Copyright (C) 2014-2026 Evan Debenham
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
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.Net;
import com.watabou.noosa.Game;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;

/**
 * Notices when the game stops drawing while it is in the foreground, e.g. two threads wait for each other.
 * Android then ends the app without a Java error, so CrashReport sees nothing. A report with what every
 * thread is doing and the debug log is written while the game hangs, the title screen offers it next time.
 */
public class HangWatch {

	private static final String FILE = "hang_report.txt";
	//loading a floor or saving runs beside the drawing, longer than this the screen never stands still
	private static final long HANG_MS = 6000;
	private static final int MAX_FRAMES = 40;

	private static volatile long lastBeat = System.currentTimeMillis();
	private static volatile Thread renderThread;
	private static volatile boolean reported = false;
	private static long reportedAt;

	//render thread, every frame
	public static void beat(){
		lastBeat = System.currentTimeMillis();
		renderThread = Thread.currentThread();
		if (reported){
			reported = false;
			DebugLog.add( "hang over after " + (lastBeat - reportedAt) / 1000 + " s, the report is withdrawn" );
			try {
				Gdx.files.local( FILE ).delete();
			} catch (Exception e){
				//never in the way of the game
			}
		}
	}

	public static void start(){
		Thread watcher = new Thread( new Runnable() {
			@Override
			public void run() {
				while (true){
					try {
						Thread.sleep( 1000 );
						long silent = System.currentTimeMillis() - lastBeat;
						//in the background nothing is drawn, that is no hang
						if (ShatteredPixelDungeon.inBackground){
							lastBeat = System.currentTimeMillis();
						} else if (!reported && silent > HANG_MS){
							report( silent );
						}
					} catch (InterruptedException e){
						return;
					} catch (Throwable t){
						//the watcher must never end the game itself
					}
				}
			}
		}, "HangWatch" );
		watcher.setDaemon( true );
		watcher.start();
	}

	private static void report( long silent ){
		reported = true;
		reportedAt = System.currentTimeMillis();
		StringBuilder sb = new StringBuilder();
		sb.append( "Pixel Dungeon COOP hang report\n" );
		sb.append( "Version: " ).append( Game.version ).append( " (" ).append( Game.versionCode ).append( ")\n" );
		sb.append( "Time: " ).append( new SimpleDateFormat( "yyyy-MM-dd HH:mm:ss", Locale.ROOT ).format( new Date() ) ).append( '\n' );
		sb.append( "Nothing drawn for " ).append( silent / 1000 ).append( " s\n" );
		sb.append( "Online: " ).append( Net.mode ).append( ", depth " ).append( Dungeon.depth )
				.append( ", heroes " ).append( Party.size() ).append( "\n\n" );

		//the drawing thread first, it is the one which stands still
		Map<Thread, StackTraceElement[]> traces = Thread.getAllStackTraces();
		Thread render = renderThread;
		if (render != null) appendThread( sb, render, traces.get( render ) );
		for (Map.Entry<Thread, StackTraceElement[]> e : traces.entrySet()){
			if (e.getKey() != render && e.getKey() != Thread.currentThread()) appendThread( sb, e.getKey(), e.getValue() );
		}

		DebugLog.add( "HANG nothing drawn for " + silent / 1000 + " s, report written" );
		sb.append( '\n' ).append( DebugLog.text() );
		try {
			Gdx.files.local( FILE ).writeString( sb.toString(), false, "UTF-8" );
		} catch (Exception e){
			//nothing more to do
		}
		DebugLog.save();
	}

	private static void appendThread( StringBuilder sb, Thread t, StackTraceElement[] trace ){
		sb.append( "Thread \"" ).append( t.getName() ).append( "\" " ).append( t.getState() ).append( '\n' );
		if (trace == null) return;
		for (int i = 0; i < trace.length && i < MAX_FRAMES; i++){
			sb.append( "\tat " ).append( trace[i] ).append( '\n' );
		}
		if (trace.length > MAX_FRAMES) sb.append( "\t..." ).append( '\n' );
		sb.append( '\n' );
	}

	//the report of a hang the game didn't come back from, it is only handed out once
	public static String takePending(){
		try {
			FileHandle f = Gdx.files.local( FILE );
			if (!f.exists()) return null;
			String text = f.readString( "UTF-8" );
			f.delete();
			return text;
		} catch (Exception e){
			return null;
		}
	}
}
