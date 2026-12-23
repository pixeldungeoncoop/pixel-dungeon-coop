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

import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.watabou.noosa.Game;
import com.watabou.utils.Bundle;
import com.watabou.utils.StateTree;

import java.io.IOException;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * The messages of an online game on top of the UDP connection (NetLink).
 *
 * Messages are bundles in the compact binary form of StateTree. Strings are numbered per session, so
 * keys and class names are only sent once. Game states go through StateSync.
 * Received messages are handed to the game in update(), which runs on the render thread.
 */
public class NetSession {

	public static final String TYPE = "t";

	//internal messages which are created locally when the connection changes
	public static final String CONNECTED    = "_connected";    //a new session started, the client says hello
	public static final String DEGRADED     = "_degraded";     //nothing received for a few seconds
	public static final String RESTORED     = "_restored";     //packets arrive again
	public static final String DISCONNECTED = "_disconnected"; //nothing received for a long time or partner left
	public static final String REJECTED     = "_rejected";     //the host refused the connection, see "reason"

	//kinds of messages on the reliable channel
	static final int K_MESSAGE = 1;
	static final int K_STATE   = 2;
	//and on the unreliable one
	static final int K_EVENT   = 3;

	public interface Handler {
		void onMessage( Bundle msg );
		void onState( StateSync.Update update );
	}

	private static Handler handler;

	private static NetLink link;

	//encoding and the string table must follow the order of the reliable channel
	static final Object sendLock = new Object();
	private static StateTree.StringTable sendTable = new StateTree.StringTable();
	private static StateTree.StringTable recvTable = new StateTree.StringTable();
	private static int generation = -1;

	private static final ConcurrentLinkedQueue<Object> inbox = new ConcurrentLinkedQueue<>();

	private static NetLink.State lastState = NetLink.State.CLOSED;

	public static void setHandler( Handler h ){
		handler = h;
	}

	public static NetLink link(){
		return link;
	}

	public static boolean connected(){
		NetLink l = link;
		if (l == null) return false;
		NetLink.State s = l.state();
		return s == NetLink.State.CONNECTED || s == NetLink.State.DEGRADED;
	}

	/**
	 * Receives the events of one link. Events of a link which was already replaced (e.g. still
	 * queued while it was closed) are ignored, they must not reach the next connection.
	 */
	private static class LinkListener implements NetLink.Listener {

		volatile NetLink owner;

		private boolean current(){
			return owner != null && owner == link;
		}

		@Override
		public void onSession( int gen ) {
			if (!current()) return;
			synchronized (sendLock){
				generation = gen;
				sendTable = new StateTree.StringTable();
				recvTable = new StateTree.StringTable();
			}
			StateSync.onNewSession();
			inbox.add(message(CONNECTED));
			//the game doesn't run in the background (e.g. the host is still in the messenger), so the
			//host is told from here and not when the game handles the partner's hello
			if (Net.isHost() && ShatteredPixelDungeon.inBackground){
				Game.vibrate(300);
				Game.platform.notifyEvent(Messages.get(Net.class, "service_title"),
						Messages.get(NetHost.class, NetHost.gameStarted ? "partner_back" : "partner_joined"));
			}
		}

		@Override
		public void onState( NetLink.State state, int reason ) {
			if (!current()) return;
			NetLink.State before = lastState;
			lastState = state;
			switch (state){
				case DEGRADED:
					inbox.add(message(DEGRADED));
					break;
				case CONNECTED:
					if (before == NetLink.State.DEGRADED || before == NetLink.State.LOST) inbox.add(message(RESTORED));
					break;
				case LOST: case CLOSED:
					Bundle d = message(DISCONNECTED);
					d.put("reason", reason);
					d.put("closed", state == NetLink.State.CLOSED);
					inbox.add(d);
					break;
				case REJECTED:
					Bundle r = message(REJECTED);
					r.put("reason", reason);
					inbox.add(r);
					break;
				default:
					break;
			}
		}

		@Override
		public void onReliable( byte[] data ) {
			if (!current()) return;
			try {
				StateTree.Reader r = new StateTree.Reader(data, recvTable);
				int kind = r.readByte();
				if (kind == K_MESSAGE){
					inbox.add(Bundle.fromTree(StateTree.read(r)));
				} else if (kind == K_STATE){
					StateSync.Update u = StateSync.receive(r);
					if (u != null) inbox.add(u);
				}
			} catch (IOException | RuntimeException e){
				//the string tables don't match anymore, only a new session helps
				Net.debug("broken message, starting a new session: " + e);
				Game.reportException(e);
				NetLink l = link;
				if (l != null) l.resetSession();
			}
		}

		@Override
		public void onUnreliable( byte[] data ) {
			if (!current()) return;
			try {
				StateTree.Reader r = new StateTree.Reader(data, null);
				if (r.readByte() == K_EVENT){
					inbox.add(Bundle.fromTree(StateTree.read(r)));
				}
			} catch (IOException | RuntimeException e){
				//a broken event is only a missing animation
			}
		}
	}

	//starts hosting, returns false if the port can't be used
	public static boolean host( int port ){
		close();
		try {
			CoopInvite invite = CoopInvite.host(new java.util.ArrayList<String>());
			LinkListener listener = new LinkListener();
			link = NetLink.host(port, invite, listener);
			listener.owner = link;
			lastState = NetLink.State.CONNECTING;
			return true;
		} catch (IOException e){
			Net.debug("can't host on port " + port + ": " + e);
			link = null;
			return false;
		}
	}

	public static boolean join( CoopInvite invite ){
		close();
		try {
			LinkListener listener = new LinkListener();
			link = NetLink.join(invite, listener);
			listener.owner = link;
			lastState = NetLink.State.CONNECTING;
			return true;
		} catch (IOException e){
			Net.debug("can't open a socket: " + e);
			link = null;
			return false;
		}
	}

	public static void close(){
		NetLink l = link;
		link = null;
		if (l != null) l.close();
		synchronized (sendLock){
			generation = -1;
		}
		inbox.clear();
		lastState = NetLink.State.CLOSED;
	}

	public static Bundle message( String type ){
		Bundle b = new Bundle();
		b.put(TYPE, type);
		return b;
	}

	//reliable and ordered
	public static void send( Bundle msg ){
		NetLink l = link;
		if (l == null) return;
		synchronized (sendLock){
			if (generation < 0) return;
			StateTree.Writer w = new StateTree.Writer(sendTable);
			w.writeByte(K_MESSAGE);
			StateTree.write(w, msg.toTree());
			l.sendReliable(w.toByteArray(), generation);
			Net.debug("send " + msg.getString(TYPE) + " (" + w.length() + " bytes)");
		}
	}

	//unreliable, for animations and sounds which the next state corrects anyway
	public static void sendEvent( Bundle msg ){
		NetLink l = link;
		if (l == null) return;
		StateTree.Writer w = new StateTree.Writer(null);
		w.writeByte(K_EVENT);
		StateTree.write(w, msg.toTree());
		int gen;
		synchronized (sendLock){
			gen = generation;
		}
		if (gen >= 0) l.sendUnreliable(w.toByteArray(), gen);
	}

	public interface StateEncoder {
		//writes a state message, false if there is nothing to send
		boolean write( StateTree.Writer w );
	}

	//encodes a state with the session's string table, in the order of the reliable channel
	static void sendState( StateEncoder encoder ){
		NetLink l = link;
		if (l == null) return;
		synchronized (sendLock){
			if (generation < 0) return;
			StateTree.Writer w = new StateTree.Writer(4096, sendTable);
			w.writeByte(K_STATE);
			if (encoder.write(w)){
				l.sendReliable(w.toByteArray(), generation);
			}
		}
	}

	//called every frame on the render thread
	//true if a newer state of the connection is already waiting, e.g. after the app was in the background
	static boolean newerStateWaiting(){
		for (Object o : inbox){
			if (!(o instanceof Bundle)) continue;
			String type = ((Bundle) o).getString(TYPE);
			if (DEGRADED.equals(type) || RESTORED.equals(type) || DISCONNECTED.equals(type)) return true;
		}
		return false;
	}

	public static void update(){
		Object o;
		while ((o = inbox.poll()) != null){
			if (handler == null) continue;
			try {
				if (o instanceof StateSync.Update){
					//only the newest state matters if several arrived in one frame
					StateSync.Update u = (StateSync.Update) o;
					Object next;
					while ((next = inbox.peek()) instanceof StateSync.Update){
						inbox.poll();
						u = ((StateSync.Update) next).after(u);
					}
					handler.onState(u);
				} else {
					Bundle b = (Bundle) o;
					String type = b.getString(TYPE);
					if (!"ev".equals(type)) Net.debug("recv " + type);
					handler.onMessage(b);
				}
			} catch (Exception e){
				Game.reportException(e);
			}
		}
	}

	public static void sendIntent( Bundle intent ){
		Bundle msg = message("intent");
		msg.put("i", intent);
		send(msg);
	}
}
