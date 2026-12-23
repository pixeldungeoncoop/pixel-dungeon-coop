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
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetLink;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetSession;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.StateSync;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndMessage;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.watabou.noosa.Game;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Iterator;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The last lines of what happened (network, game log, caught errors), to be shared through a messenger
 * when something goes wrong on a phone. It is saved when the app goes into the background or crashes,
 * so the next start still has the log of the session before.
 */
public class DebugLog {

	private static final String FILE = "debug_log.txt";
	private static final int MAX_LINES = 2000;

	private static final ArrayDeque<String> lines = new ArrayDeque<>();
	//the log of the session before this one, read once at the start
	private static String previous = null;
	private static boolean previousRead = false;

	private static final SimpleDateFormat TIME = new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT);

	public static void add( String text ){
		if (text == null) return;
		String line;
		synchronized (TIME){
			line = TIME.format(new Date()) + " " + text;
		}
		synchronized (lines){
			lines.addLast(line);
			while (lines.size() > MAX_LINES) lines.removeFirst();
		}
	}

	public static void error( Throwable e ){
		StringWriter sw = new StringWriter();
		e.printStackTrace(new PrintWriter(sw));
		add("ERROR " + sw);
	}

	//a game log line, without colour marks and with the players' names
	public static void gameLog( String text ){
		if (text == null || text.isEmpty() || text.equals("\n")) return;
		StringBuilder sb = new StringBuilder(text.length());
		for (int i = 0; i < text.length(); i++){
			char c = text.charAt(i);
			if (c == CoopUI.LOG_TAG && i + 1 < text.length()){
				sb.append('S').append((char)(text.charAt(++i) + 1));
			} else if (c >= ' '){
				sb.append(c);
			}
		}
		add("log " + sb);
	}

	private static void readPrevious(){
		if (previousRead) return;
		previousRead = true;
		try {
			FileHandle f = Gdx.files.local(FILE);
			if (f.exists()) previous = f.readString("UTF-8");
		} catch (Exception e){
			previous = null;
		}
	}

	//called when the app goes into the background, Android may end it there without warning
	public static void save(){
		try {
			readPrevious();
			Gdx.files.local(FILE).writeString(currentText(), false, "UTF-8");
			BalanceLog.save();
		} catch (Exception e){
			//the log must never get in the way
		}
	}

	private static String currentText(){
		StringBuilder sb = new StringBuilder();
		synchronized (lines){
			for (String l : lines) sb.append(l).append('\n');
		}
		return sb.toString();
	}

	//the last n game log lines, newest last (for the test scripts)
	public static String lastGameLog( int n ){
		ArrayDeque<String> result = new ArrayDeque<>();
		synchronized (lines){
			for (Iterator<String> it = lines.descendingIterator(); it.hasNext() && result.size() < n; ){
				String l = it.next();
				int i = l.indexOf(' ');
				if (l.startsWith("log ", i + 1)) result.addFirst(l.substring(i + 5));
			}
		}
		return String.join(" | ", result);
	}

	private static final Pattern IPV4 = Pattern.compile("(?<![\\d.])\\d{1,3}(?:\\.\\d{1,3}){3}(?![\\d.])");
	private static final Pattern IPV6 = Pattern.compile("(?<![\\w:.])(?=[0-9a-fA-F:]*:[0-9a-fA-F:]*:)(?=[0-9a-fA-F:]*(?:::|(?::[0-9a-fA-F]{1,4}){3}))[0-9a-fA-F:]{3,}(?:%\\w+)?");

	//the log is passed on: it says nothing about where the players are
	static String withoutAddresses( String text ){
		return IPV6.matcher(IPV4.matcher(text).replaceAll("<IPv4>")).replaceAll("<IPv6>");
	}

	public static String text(){
		readPrevious();
		StringBuilder sb = new StringBuilder();
		sb.append("Pixel Dungeon COOP debug log\n");
		sb.append("Version: ").append(Game.version).append(" (").append(Game.versionCode).append(")\n");
		if (Gdx.app != null){
			sb.append("System: ").append(Gdx.app.getType()).append(' ').append(Gdx.app.getVersion()).append('\n');
		}
		sb.append("Language: ").append(Messages.lang().code()).append('\n');
		sb.append("Online: ").append(Net.mode).append(", player ").append(Net.localHeroIndex + 1)
				.append(", depth ").append(Dungeon.depth).append(", heroes ").append(Party.size()).append('\n');
		NetLink link = NetSession.link();
		if (link != null){
			sb.append("Connection: ").append(link.state()).append(link.viaRelay() ? " over relay" : " direct")
					.append(", rtt ").append(link.rtt()).append(" ms, relays ").append(link.relaysConnected())
					.append('/').append(link.relayCount()).append(", public ").append(link.publicCandidate())
					.append(link.symmetricNat() ? " (symmetric NAT)" : "").append('\n');
			sb.append("Traffic: sent ").append(link.bytesSent() / 1024).append(" KB, received ")
					.append(link.bytesReceived() / 1024).append(" KB, keyframes ").append(StateSync.keyframes)
					.append(", resyncs ").append(StateSync.resyncs).append('\n');
		}
		sb.append("\n--- this session ---\n");
		sb.append(currentText());
		if (previous != null && !previous.isEmpty()){
			sb.append("\n--- session before ---\n");
			sb.append(previous);
		}
		return withoutAddresses(sb.toString()) + BalanceLog.text();
	}

	//hands the log to a messenger (Android) or saves it and copies it (desktop)
	public static void share(){
		String text = text();
		String name = "spd-koop-log-" + new SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(new Date()) + ".txt";
		String result = Game.platform.shareFile(name, "text/plain", text.getBytes(StandardCharsets.UTF_8),
				Messages.get(DebugLog.class, "share_text"));
		if (result != null && ShatteredPixelDungeon.scene() != null){
			ShatteredPixelDungeon.scene().addToFront(new WndMessage(result.isEmpty()
					? Messages.get(DebugLog.class, "copied")
					: Messages.get(DebugLog.class, "saved", result)));
		}
	}
}
