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
package com.shatteredpixel.shatteredpixeldungeon.coop.net;

import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.coop.SaveTransfer;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndMessage;
import com.watabou.noosa.Game;
import com.watabou.utils.Callback;
import com.watabou.utils.PlatformSupport;
import com.watabou.utils.StateTree;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;

/**
 * The invite which the host shares through a messenger, and the answer the client can send back
 * when it can't reach the host directly (docs/networking.md, 4).
 *
 * An invite contains every address the host can be reached at and a random 256 bit secret. Only who
 * has the invite can connect, the secret never leaves the two devices except inside the invite.
 * Both are one line of text, so they work as a file and as a copied message.
 */
public class CoopInvite {

	public static final String INVITE_PREFIX = "SPDKOOP1I.";
	public static final String ANSWER_PREFIX = "SPDKOOP1A.";

	public static final String INVITE_FILE = "spd-koop-einladung.spdkoop";
	public static final String ANSWER_FILE = "spd-koop-antwort.spdkoop";
	public static final String MIME_TYPE = "application/octet-stream";

	private static final int FORMAT = 1;
	//answers carry the time they were made, old ones are ignored
	private static final int ANSWER_FORMAT = 2;
	public static final long ANSWER_MAX_AGE = 15 * 60 * 1000;

	public static final int ID_LENGTH = 8;
	public static final int SECRET_LENGTH = 32;

	public final byte[] id;
	public final byte[] secret;
	//the relay brokers of the host (MqttRelay URLs), the client uses them in addition to its own
	public final ArrayList<String> brokers;
	public final int protocol;
	public final int version;
	public final ArrayList<String> candidates;

	private CoopInvite( byte[] id, byte[] secret, int protocol, int version, ArrayList<String> candidates,
	                    ArrayList<String> brokers ){
		this.id = id;
		this.secret = secret;
		this.brokers = MqttRelay.normalizeAll(brokers);
		this.protocol = protocol;
		this.version = version;
		this.candidates = candidates;
	}

	//*********
	//* Host  *
	//*********

	//the current invite of this host with the given addresses and the brokers of this device
	public static CoopInvite host( ArrayList<String> candidates ){
		return host(candidates, MqttRelay.configured());
	}

	//the current invite of this host with the given addresses and brokers, created on first use
	public static CoopInvite host( ArrayList<String> candidates, ArrayList<String> brokers ){
		byte[] key = Base64Url.decode(SPDSettings.coopHostKey());
		if (key == null || key.length != ID_LENGTH + SECRET_LENGTH){
			renewHostKey();
			key = Base64Url.decode(SPDSettings.coopHostKey());
		}
		return new CoopInvite(Arrays.copyOf(key, ID_LENGTH), Arrays.copyOfRange(key, ID_LENGTH, key.length),
				NetLink.PROTOCOL, Game.versionCode, candidates, brokers);
	}

	//invalidates all invites shared so far
	public static void renewHostKey(){
		SPDSettings.coopHostKey(Base64Url.encode(NetCrypto.randomBytes(ID_LENGTH + SECRET_LENGTH)));
	}

	public String encode(){
		StateTree.Writer w = new StateTree.Writer(null);
		w.writeByte(FORMAT);
		w.writeVarint(protocol);
		w.writeVarint(version);
		w.writeBytes(id, 0, id.length);
		w.writeBytes(secret, 0, secret.length);
		writeCandidates(w, candidates);
		//added later at the end, an invite without it has no brokers of the host
		writeCandidates(w, brokers);
		return INVITE_PREFIX + Base64Url.encode(w.toByteArray());
	}

	//finds an invite in a text (a file or a whole message), null if there is none
	public static CoopInvite decode( String text ){
		byte[] data = Base64Url.decode(token(text, INVITE_PREFIX));
		if (data == null) return null;
		try {
			StateTree.Reader r = new StateTree.Reader(data, null);
			if (r.readByte() != FORMAT) return null;
			int protocol = (int) r.readVarint();
			int version = (int) r.readVarint();
			byte[] id = r.readBytes(ID_LENGTH);
			byte[] secret = r.readBytes(SECRET_LENGTH);
			ArrayList<String> candidates = readCandidates(r);
			ArrayList<String> brokers = r.remaining() > 0 ? readCandidates(r) : new ArrayList<String>();
			return new CoopInvite(id, secret, protocol, version, candidates, brokers);
		} catch (IOException e){
			return null;
		}
	}

	//************
	//* Answers  *
	//************

	//the client's addresses for the host, signed with the invite's secret
	public String encodeAnswer( ArrayList<String> clientCandidates ){
		return encodeAnswer(clientCandidates, System.currentTimeMillis());
	}

	String encodeAnswer( ArrayList<String> clientCandidates, long created ){
		StateTree.Writer w = new StateTree.Writer(null);
		w.writeByte(ANSWER_FORMAT);
		w.writeBytes(id, 0, id.length);
		w.writeVarint(created / 1000);
		writeCandidates(w, clientCandidates);
		byte[] body = w.toByteArray();
		byte[] mac = Arrays.copyOf(NetCrypto.hmac(secret, "spdkoop answer".getBytes(), body), 16);
		w.writeBytes(mac, 0, mac.length);
		return ANSWER_PREFIX + Base64Url.encode(w.toByteArray());
	}

	/**
	 * The client's addresses from a current answer to this invite. Null for anything else: no answer,
	 * an answer to another invite, or an old one (e.g. opened again later) - those simply do nothing.
	 */
	public ArrayList<String> decodeAnswer( String text ){
		byte[] data = Base64Url.decode(token(text, ANSWER_PREFIX));
		if (data == null || data.length < 1 + ID_LENGTH + 16) return null;
		byte[] body = Arrays.copyOf(data, data.length - 16);
		byte[] mac = Arrays.copyOfRange(data, data.length - 16, data.length);
		byte[] expected = Arrays.copyOf(NetCrypto.hmac(secret, "spdkoop answer".getBytes(), body), 16);
		if (!NetCrypto.equal(mac, expected)) return null;
		try {
			StateTree.Reader r = new StateTree.Reader(body, null);
			if (r.readByte() != ANSWER_FORMAT) return null;
			if (!Arrays.equals(r.readBytes(ID_LENGTH), id)) return null;
			long age = System.currentTimeMillis() - r.readVarint() * 1000;
			//a little time in the future is allowed, the clocks of two phones differ
			if (age > ANSWER_MAX_AGE || age < -2 * 60 * 1000) return null;
			return readCandidates(r);
		} catch (IOException e){
			return null;
		}
	}

	public static boolean isAnswer( String text ){
		return text != null && text.contains(ANSWER_PREFIX);
	}

	public static boolean isInvite( String text ){
		return text != null && text.contains(INVITE_PREFIX);
	}

	//**************************************
	//* Files and messages from other apps *
	//**************************************

	private static volatile String incoming;

	//called by the platform (any thread) when an invite, answer or save export was opened with this app
	public static boolean receive( String text ){
		if (isInvite(text) || isAnswer(text) || SaveTransfer.isExport(text)){
			incoming = text;
			return true;
		}
		return false;
	}

	/**
	 * Lets the player open a saved invite or answer file. The content goes the same way as a file
	 * opened from a messenger (Net.routeIncoming), anything else gets a short explanation.
	 */
	public static void openFile(){
		boolean started = Game.platform.pickTextFile(Messages.get(CoopInvite.class, "open_title"),
				new PlatformSupport.TextFileListener() {
			@Override
			public void onText( String text ) {
				if (text == null || receive(text)) return;
				Game.runOnRenderThread(new Callback() {
					@Override
					public void call() {
						Game.scene().addToFront(new WndMessage(Messages.get(CoopInvite.class, "not_coop_file")));
					}
				});
			}
		});
		if (!started){
			Game.scene().addToFront(new WndMessage(Messages.get(CoopInvite.class, "no_file_dialog")));
		}
	}

	public static String peekIncoming(){
		return incoming;
	}

	public static String takeIncoming(){
		String s = incoming;
		incoming = null;
		return s;
	}

	//***************
	//* Addresses   *
	//***************

	//the addresses of this device which another device might reach, as "address:port"
	public static ArrayList<String> localCandidates( int port ){
		ArrayList<String> result = new ArrayList<>();
		try {
			for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())){
				if (!ni.isUp() || ni.isLoopback()) continue;
				for (InetAddress a : Collections.list(ni.getInetAddresses())){
					if (a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isAnyLocalAddress()) continue;
					if (a instanceof Inet4Address || a instanceof Inet6Address){
						result.add(format(a, port));
					}
				}
			}
		} catch (Exception e) {
			//no network information available
		}
		return result;
	}

	public static String format( InetAddress a, int port ){
		String host = a.getHostAddress();
		int scope = host.indexOf('%');
		if (scope >= 0) host = host.substring(0, scope);
		return a instanceof Inet6Address ? "[" + host + "]:" + port : host + ":" + port;
	}

	//parses "address:port" without any name lookup, null if it isn't a numeric address
	public static InetSocketAddress parse( String candidate ){
		try {
			int colon = candidate.lastIndexOf(':');
			if (colon <= 0) return null;
			String host = candidate.substring(0, colon);
			int port = Integer.parseInt(candidate.substring(colon + 1));
			if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);
			if (!host.matches("[0-9a-fA-F:.]+")) return null;
			return new InetSocketAddress(InetAddress.getByName(host), port);
		} catch (Exception e){
			return null;
		}
	}

	private static void writeCandidates( StateTree.Writer w, ArrayList<String> candidates ){
		int n = Math.min(candidates.size(), 16);
		w.writeVarint(n);
		for (int i = 0; i < n; i++) w.writeString(candidates.get(i));
	}

	private static ArrayList<String> readCandidates( StateTree.Reader r ) throws IOException {
		int n = r.readCount();
		ArrayList<String> result = new ArrayList<>();
		for (int i = 0; i < n && i < 16; i++) result.add(r.readString());
		return result;
	}

	private static String token( String text, String prefix ){
		if (text == null) return null;
		int start = text.indexOf(prefix);
		if (start < 0) return null;
		start += prefix.length();
		int end = start;
		while (end < text.length() && Base64Url.isChar(text.charAt(end))) end++;
		return text.substring(start, end);
	}

	//base64 with the URL alphabet and without padding, so the line survives messengers and links
	public static class Base64Url {

		private static final char[] ALPHABET =
				"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_".toCharArray();

		public static boolean isChar( char c ){
			return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '_';
		}

		public static String encode( byte[] data ){
			StringBuilder sb = new StringBuilder();
			int buffer = 0, bits = 0;
			for (byte b : data){
				buffer = (buffer << 8) | (b & 0xFF);
				bits += 8;
				while (bits >= 6){
					bits -= 6;
					sb.append(ALPHABET[(buffer >> bits) & 63]);
				}
			}
			if (bits > 0) sb.append(ALPHABET[(buffer << (6 - bits)) & 63]);
			return sb.toString();
		}

		public static byte[] decode( String s ){
			if (s == null || s.isEmpty()) return null;
			byte[] out = new byte[s.length() * 6 / 8];
			int buffer = 0, bits = 0, n = 0;
			for (int i = 0; i < s.length(); i++){
				char c = s.charAt(i);
				int v;
				if (c >= 'A' && c <= 'Z') v = c - 'A';
				else if (c >= 'a' && c <= 'z') v = c - 'a' + 26;
				else if (c >= '0' && c <= '9') v = c - '0' + 52;
				else if (c == '-') v = 62;
				else if (c == '_') v = 63;
				else return null;
				buffer = (buffer << 6) | v;
				bits += 6;
				if (bits >= 8){
					bits -= 8;
					if (n < out.length) out[n++] = (byte)(buffer >> bits);
				}
			}
			return Arrays.copyOf(out, n);
		}
	}
}
