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

import com.watabou.noosa.Game;
import com.watabou.utils.StateTree;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * The UDP connection of an online game (docs/networking.md, 3 and 4).
 *
 * - Handshake: ECDH with the secret of the invite, a cookie protects the host against spoofed requests.
 * - Every data packet is encrypted and authenticated with AES-GCM.
 * - Channel R: reliable and ordered, large messages are split into fragments. Channel U: unreliable.
 * - Packets carry acknowledgements of the last 33 received packets, lost data is sent again quickly.
 * - A session survives a change of address (e.g. WLAN to mobile data), the host keeps it for 10 minutes.
 * - STUN finds the public address for invites, the host can punch through NATs with an answer of the client.
 *
 * All socket work happens on one network thread. Listener calls happen on that thread as well.
 */
public class NetLink {

	//increased whenever the protocol changes, both sides must match exactly
	//3: acknowledgements cover all 64 packets before the highest one
	public static final int PROTOCOL = 3;

	public enum State {
		CONNECTING, CONNECTED, DEGRADED, LOST, REJECTED, CLOSED
	}

	public static final int REASON_NONE        = 0;
	public static final int REASON_VERSION     = 1;
	public static final int REASON_INVITE      = 2;
	public static final int REASON_LOCKED      = 3;
	public static final int REASON_UNREACHABLE = 4;
	public static final int REASON_LEFT        = 5;

	public interface Listener {
		//a new session started: both reliable channels start empty
		void onSession( int generation );
		void onState( State state, int reason );
		void onReliable( byte[] data );
		void onUnreliable( byte[] data );
	}

	private static final byte M0 = 'S';
	private static final byte M1 = 'K';

	private static final int T_HELLO   = 1;
	private static final int T_COOKIE  = 2;
	private static final int T_WELCOME = 3;
	private static final int T_REJECT  = 4;
	private static final int T_DATA    = 5;
	private static final int T_UNKNOWN = 6;
	private static final int T_PUNCH   = 7;

	private static final int I_RELIABLE   = 1;
	private static final int I_UNRELIABLE = 2;
	private static final int I_CLOSE      = 3;

	private static final int DIR_C2H = 1;
	private static final int DIR_H2C = 2;

	//fits into a Tailscale tunnel (MTU 1280) and mobile networks without IP fragmentation
	private static final int MAX_PACKET = 1200;
	private static final int DATA_HEADER = 12;
	private static final int MAX_PLAIN = MAX_PACKET - DATA_HEADER - NetCrypto.TAG_LENGTH;
	private static final int FRAGMENT = 1000;
	private static final int HELLO_SIZE = 200;
	private static final int NONCE = 16;
	private static final int COOKIE = 16;
	private static final int MAX_IN_FLIGHT = 256;
	//fragments on the way at the same time: never more than one acknowledgement can cover. The public
	//relays lose (or hold back) bursts, fewer at a time arrive faster there (docs/networking.md, 3.3)
	private static final int MAX_UNACKED_SENT = 48;
	private static final int MAX_UNACKED_SENT_RELAY = 16;
	//highest packet number and 64 bits for the packets before it
	private static final int ACK_HEADER = 12;
	private static final int MAX_UNACKED = 4096;

	//several keepalives fit into the time until a connection counts as disturbed, single losses don't matter
	private static final long KEEPALIVE      = 500;
	private static final boolean TRACE = Boolean.getBoolean("spd.coop.trace");
	private static final long DEGRADED_AFTER = 3000;
	private static final long LOST_AFTER     = 20000;
	private static final long SESSION_KEEP   = 10 * 60 * 1000;
	private static final long HELLO_INTERVAL = 500;
	private static final long JOIN_TIMEOUT   = 5 * 60 * 1000;
	private static final long PUNCH_INTERVAL = 250;
	private static final long PUNCH_TIME     = 90 * 1000;
	private static final long STUN_INTERVAL  = 20 * 1000;

	//free public STUN servers, no account needed
	private static final String[] STUN_SERVERS = {
			"stun.l.google.com:19302", "stun1.l.google.com:19302", "stun2.l.google.com:19302",
			"stun3.l.google.com:19302", "stun4.l.google.com:19302", "stun.cloudflare.com:3478"
	};
	//name lookup again while no server is known (e.g. no network at the start), and from time to time
	private static final long STUN_LOOKUP_RETRY   = 10 * 1000;
	private static final long STUN_LOOKUP_REFRESH = 10 * 60 * 1000;
	//requests while the address is unknown, answers to the last few requests are all accepted
	private static final long STUN_RETRY = 500;
	private static final int STUN_TRANSACTIONS = 16;

	//debug only: simulated packet loss in percent and delay in ms (docs/networking.md, 7)
	public static volatile int simLoss = Integer.getInteger("spd.coop.loss", 0);
	public static volatile int simDelay = Integer.getInteger("spd.coop.delay", 0);

	private final boolean isHost;
	private final Listener listener;
	private final Object lock = new Object();
	private final DatagramSocket socket;
	private volatile boolean running = true;
	private final ArrayList<Runnable> events = new ArrayList<>();

	private State state = State.CONNECTING;
	private int generation = 0;

	private final CoopInvite invite;

	//host
	private final byte[] cookieKey = NetCrypto.randomBytes(32);
	private final HashMap<Integer, Session> pending = new HashMap<>();
	//senders whose packets failed authentication: {count, start of the window, blocked until}
	private final HashMap<String, long[]> authFailures = new HashMap<>();
	private static final int AUTH_FAILURES = 5;
	private static final long AUTH_WINDOW = 60 * 1000;
	private final ArrayList<InetSocketAddress> punchTargets = new ArrayList<>();
	private long punchUntil = 0;
	private long nextPunch = 0;
	private final HashMap<InetSocketAddress, Long> unknownReplies = new HashMap<>();

	//client
	private final ArrayList<InetSocketAddress> targets = new ArrayList<>();
	private final HashMap<InetSocketAddress, byte[]> cookies = new HashMap<>();
	private byte[] clientNonce;
	private KeyPair clientKeys;
	private long nextHello = 0;
	//not before the handshake has started: the network thread already runs while the link is set up
	private long joinUntil = Long.MAX_VALUE;

	private Session session;

	//STUN
	private final ArrayList<InetSocketAddress> stunServers = new ArrayList<>();
	private final ArrayDeque<byte[]> stunTransactions = new ArrayDeque<>();
	private long nextStun = 0;
	private long nextStunLookup = 0;
	private volatile boolean stunLookupRunning = false;
	//the public address each server reported
	private final HashMap<InetSocketAddress, String> stunMappings = new HashMap<>();
	private volatile String publicCandidate;
	//servers reported different ports: the NAT changes the port per destination, punching can't work
	private volatile boolean symmetricNat = false;

	//statistics for the debug display
	private volatile long bytesSent, bytesReceived;
	private volatile int lastRtt;

	private final PriorityQueue<Delayed> delayed = new PriorityQueue<>();

	//relays over public MQTT brokers (docs/networking.md, 4.5) and what they received
	private final ArrayList<MqttRelay> relays = new ArrayList<>();
	private ArrayList<String> relayUrls = new ArrayList<>();
	private final ConcurrentLinkedQueue<Object[]> relayIn = new ConcurrentLinkedQueue<>();
	//everything on the public brokers is sealed with this key: anyone may read the topics there
	private byte[] relayKey;
	//joining: at first only addresses of the own network (e.g. the WLAN) are asked, then all others and the relays
	private static final long LAN_FIRST = 1000;
	//the client waits this long for a direct answer before it takes one over a relay
	private static final long RELAY_GRACE = 1500;
	private long handshakeStart;
	private byte[] relayWelcome;
	private int rejectReason = REASON_NONE;
	private long rejectSince;
	private static final long REJECT_GRACE = 4000;
	private InetSocketAddress relayWelcomeFrom;
	private final Random simRandom = new Random();

	private static class Delayed implements Comparable<Delayed> {
		long time;
		DatagramPacket packet;

		@Override
		public int compareTo( Delayed o ) {
			return Long.compare(time, o.time);
		}
	}

	private static class Out {
		byte[] data;
		boolean more;
		long lastSent = -1;
		int sends;
	}

	private static class Sent {
		int[] messages;
		long time;
	}

	private static class In {
		byte[] data;
		boolean more;
	}

	private class Session {
		int id;
		InetSocketAddress peer;
		byte[] sendKey, recvKey;
		int sendDir, recvDir;
		byte[] welcome;
		byte[] nonce;
		long created;

		long sendSeq = 1;
		long recvHighest = 0;
		long recvBits = 0;
		long lastRecv, lastSend;
		//last packet which came directly, not over a relay
		long lastDirect;
		boolean ackDue;
		boolean authenticated;
		double srtt = 150;
		//how much the round trip time varies, relays vary a lot
		double rttvar = 75;

		int nextOutSeq = 0;
		final TreeMap<Integer, Out> unacked = new TreeMap<>();
		final HashMap<Long, Sent> sent = new HashMap<>();
		final ArrayDeque<byte[]> unreliable = new ArrayDeque<>();

		int nextInSeq = 0;
		final HashMap<Integer, In> early = new HashMap<>();
		StateTree.Writer assembling;

		State shownState = State.CONNECTED;
	}

	//***********************
	//*  Creation and API   *
	//***********************

	private NetLink( boolean isHost, CoopInvite invite, int port, Listener listener ) throws IOException {
		this.isHost = isHost;
		this.invite = invite;
		this.listener = listener;
		if (isHost){
			socket = new DatagramSocket(null);
			socket.setReuseAddress(true);
			socket.bind(new InetSocketAddress(port));
		} else {
			socket = new DatagramSocket();
		}
		socket.setSoTimeout(10);
		try {
			socket.setReceiveBufferSize(256 * 1024);
			socket.setSendBufferSize(256 * 1024);
		} catch (IOException e){
			//the defaults work too
		}
		Thread t = new Thread(){
			@Override
			public void run() {
				loop();
			}
		};
		t.setName("Coop Net Thread");
		t.setDaemon(true);
		t.start();
		startRelays();
	}

	//both devices meet on topics only the holders of the invite can know
	private void startRelays(){
		byte[] h = NetCrypto.hmac(invite.secret, "spdkoop relay".getBytes(), invite.id);
		StringBuilder base = new StringBuilder();
		for (int i = 0; i < 16; i++) base.append(Integer.toHexString((h[i] & 0xFF) | 0x100).substring(1));
		relayKey = Arrays.copyOf(NetCrypto.hmac(invite.secret, "spdkoop relay key".getBytes(), invite.id), 16);
		String toHost = base + "/h", toClient = base + "/c";
		MqttRelay.Sink sink = new MqttRelay.Sink() {
			@Override
			public void received( MqttRelay relay, byte[] data ) {
				relayIn.add(new Object[]{relay.address, data});
			}
		};
		ArrayList<String> urls = new ArrayList<>();
		//the client takes the host's brokers first: there it surely meets the host, even if its own list differs
		if (!isHost) urls.addAll(invite.brokers);
		urls.addAll(MqttRelay.configured());
		relayUrls = MqttRelay.normalizeAll(urls);
		for (String url : relayUrls){
			relays.add(MqttRelay.forUrl(url, isHost ? toHost : toClient, isHost ? toClient : toHost, sink));
		}
	}

	//the brokers this link uses (MqttRelay URLs), chosen when it started
	public ArrayList<String> relayUrls(){
		return new ArrayList<>(relayUrls);
	}

	//how many brokers this link uses
	public int relayCount(){
		return relays.size();
	}

	//true if the partner is currently reached over a relay instead of directly
	public boolean viaRelay(){
		synchronized (lock){
			return session != null && MqttRelay.isRelay(session.peer);
		}
	}

	public int relaysConnected(){
		int n = 0;
		for (MqttRelay r : relays) if (r.connected()) n++;
		return n;
	}

	//starts hosting with the given invite on the given port
	public static NetLink host( int port, CoopInvite invite, Listener listener ) throws IOException {
		return new NetLink(true, invite, port, listener);
	}

	//connects to the host of an invite, trying all of its addresses at once
	public static NetLink join( CoopInvite invite, Listener listener ) throws IOException {
		NetLink link = new NetLink(false, invite, 0, listener);
		synchronized (link.lock){
			//debug: -Dspd.coop.relayonly=true acts like a host which can't be reached directly
			if (!Boolean.getBoolean("spd.coop.relayonly")){
				for (String c : invite.candidates){
					InetSocketAddress a = CoopInvite.parse(c);
					if (a != null && !link.targets.contains(a)) link.targets.add(a);
				}
			}
			for (MqttRelay r : link.relays) link.targets.add(r.address);
			link.startHandshake(System.currentTimeMillis());
		}
		return link;
	}

	public int localPort(){
		return socket.getLocalPort();
	}

	public boolean isHost(){
		return isHost;
	}

	public CoopInvite invite(){
		return invite;
	}

	//the address of this device as seen from the internet (via STUN), null if unknown
	public String publicCandidate(){
		return publicCandidate;
	}

	//all addresses another device might reach this one at
	public ArrayList<String> candidates(){
		ArrayList<String> result = CoopInvite.localCandidates(localPort());
		String pub = publicCandidate;
		if (pub != null && !result.contains(pub)) result.add(pub);
		return result;
	}

	public State state(){
		synchronized (lock){
			return state;
		}
	}

	public int rtt(){
		return lastRtt;
	}

	//single round trip times since the last call, for the graph in the game (NetGraph)
	private final int[] rttHistory = new int[256];
	private int rttHistoryCount = 0;

	private void recordRtt( int rtt ){
		synchronized (rttHistory){
			if (rttHistoryCount < rttHistory.length) rttHistory[rttHistoryCount++] = rtt;
		}
	}

	public int[] takeRtts(){
		synchronized (rttHistory){
			int[] result = Arrays.copyOf(rttHistory, rttHistoryCount);
			rttHistoryCount = 0;
			return result;
		}
	}

	public long bytesSent(){
		return bytesSent;
	}

	public long bytesReceived(){
		return bytesReceived;
	}

	//queues a reliable message, it is dropped if the session changed since the caller's generation
	public boolean sendReliable( byte[] data, int gen ){
		synchronized (lock){
			if (session == null || gen != generation) return false;
			//the partner has been gone for long: instead of an endless backlog, the session ends.
			//The client connects again with a new one and gets the whole state.
			if (session.unacked.size() > MAX_UNACKED){
				Net.debug("send queue full, dropping the session");
				if (isHost){
					session = null;
					setState(State.LOST, REASON_NONE);
				} else {
					startHandshake(System.currentTimeMillis());
				}
				return false;
			}
			int off = 0;
			do {
				int n = Math.min(FRAGMENT, data.length - off);
				Out o = new Out();
				o.data = Arrays.copyOfRange(data, off, off + n);
				off += n;
				o.more = off < data.length;
				session.unacked.put(session.nextOutSeq++, o);
			} while (off < data.length);
			return true;
		}
	}

	public void sendUnreliable( byte[] data, int gen ){
		if (data.length > MAX_PLAIN - 16) return;
		synchronized (lock){
			if (session == null || gen != generation) return;
			if (session.unreliable.size() > 128) session.unreliable.poll();
			session.unreliable.add(data);
		}
	}

	//host: sends packets to the client's addresses from an answer, so both NATs let the connection through
	public void punch( ArrayList<String> candidates ){
		synchronized (lock){
			for (String c : candidates){
				InetSocketAddress a = CoopInvite.parse(c);
				if (a != null && !punchTargets.contains(a)) punchTargets.add(a);
			}
			punchUntil = System.currentTimeMillis() + PUNCH_TIME;
			nextPunch = 0;
		}
	}

	//drops the current session after a protocol error. The client connects again by itself.
	public void resetSession(){
		synchronized (lock){
			if (session == null) return;
			if (isHost){
				session = null;
				setState(State.LOST, REASON_NONE);
			} else {
				startHandshake(System.currentTimeMillis());
			}
		}
	}

	public void close(){
		close(true);
	}

	//notifyPeer false is like a crash of the app: the other side only notices the silence
	void close( boolean notifyPeer ){
		synchronized (lock){
			if (notifyPeer && session != null && session.authenticated){
				//tell the other side, this is only a courtesy and may get lost
				for (int i = 0; i < 2; i++){
					StateTree.Writer w = ackHeader(session);
					w.writeByte(I_CLOSE);
					sendData(session, w, System.currentTimeMillis());
				}
			}
			running = false;
			session = null;
			state = State.CLOSED;
		}
		for (MqttRelay r : relays) r.close();
		socket.close();
	}

	//*******************
	//*  Network loop   *
	//*******************

	private void loop(){
		byte[] buf = new byte[2048];
		DatagramPacket p = new DatagramPacket(buf, buf.length);
		while (running){
			try {
				p.setLength(buf.length);
				socket.receive(p);
				long now = System.currentTimeMillis();
				synchronized (lock){
					bytesReceived += p.getLength();
					if (simLoss <= 0 || simRandom.nextInt(100) >= simLoss){
						handle(buf, p.getLength(), (InetSocketAddress) p.getSocketAddress(), now);
					}
				}
			} catch (SocketTimeoutException e){
				//nothing received
			} catch (IOException e){
				if (!running) break;
				Net.debug("socket error " + e);
				try { Thread.sleep(50); } catch (InterruptedException ie) { /* ignored */ }
			} catch (Exception e){
				//a broken packet must never stop the connection
				Game.reportException(e);
			}
			try {
				synchronized (lock){
					long now = System.currentTimeMillis();
					Object[] r;
					while ((r = relayIn.poll()) != null){
						bytesReceived += ((byte[]) r[1]).length;
						//whatever wasn't sealed with the key of the invite comes from a stranger
						byte[] data = NetCrypto.openEnvelope(relayKey, (byte[]) r[1]);
						if (data == null) continue;
						if (simLoss <= 0 || simRandom.nextInt(100) >= simLoss){
							handle(data, data.length, (InetSocketAddress) r[0], now);
						}
					}
					pump(now);
				}
			} catch (Exception e){
				Game.reportException(e);
			}
			dispatchEvents();
		}
		dispatchEvents();
	}

	private void dispatchEvents(){
		ArrayList<Runnable> run;
		synchronized (lock){
			if (events.isEmpty()) return;
			run = new ArrayList<>(events);
			events.clear();
		}
		for (Runnable r : run){
			try {
				r.run();
			} catch (Exception e){
				Game.reportException(e);
			}
		}
	}

	private void setState( final State s, final int reason ){
		if (state == s) return;
		state = s;
		Net.debug("link state " + s + " reason " + reason);
		events.add(() -> listener.onState(s, reason));
	}

	private void newSession( Session s ){
		session = s;
		final int gen = ++generation;
		events.add(() -> listener.onSession(gen));
		s.shownState = State.CONNECTED;
		setState(State.CONNECTED, REASON_NONE);
	}

	private void rawSend( byte[] data, int len, InetSocketAddress to, long now ){
		if (MqttRelay.isRelay(to)){
			//over every relay at once: if one broker fails, the others still deliver, copies are ignored
			if (simLoss > 0 && simRandom.nextInt(100) < simLoss) return;
			byte[] envelope = NetCrypto.sealEnvelope(relayKey, data, len);
			for (MqttRelay r : relays) r.send(envelope);
			bytesSent += len;
			return;
		}
		DatagramPacket p = new DatagramPacket(Arrays.copyOf(data, len), len, to);
		if (simLoss > 0 && simRandom.nextInt(100) < simLoss) return;
		if (simDelay > 0){
			Delayed d = new Delayed();
			d.time = now + simDelay + simRandom.nextInt(simDelay / 4 + 1);
			d.packet = p;
			delayed.add(d);
			return;
		}
		try {
			socket.send(p);
			bytesSent += len;
		} catch (IOException e){
			//unreachable address or no network, the packet is sent again later
		}
	}

	private static boolean isOurs( byte[] b, int len ){
		return len >= 4 && b[0] == M0 && b[1] == M1 && (b[2] & 0xFF) == PROTOCOL;
	}

	private void handle( byte[] b, int len, InetSocketAddress from, long now ){
		if (isStun(b, len)){
			handleStun(b, len, from);
			return;
		}
		if (len < 4 || b[0] != M0 || b[1] != M1) return;
		if ((b[2] & 0xFF) != PROTOCOL){
			//only answer a hello of another version, so the player gets a clear message
			if (isHost && (b[3] & 0xFF) == T_HELLO && len >= 4 + 8 + NONCE){
				reject(Arrays.copyOfRange(b, 12, 12 + NONCE), REASON_VERSION, from, now);
			}
			//the reject of a host with another version is understood, whatever it says
			if (!isHost && (b[3] & 0xFF) == T_REJECT && session == null && matchesNonce(b, len) && rejectReason == REASON_NONE){
				rejectReason = REASON_VERSION;
				rejectSince = now;
			}
			return;
		}
		int type = b[3] & 0xFF;
		if (isHost){
			switch (type){
				case T_HELLO: hostHello(b, len, from, now); break;
				case T_DATA:  hostData(b, len, from, now); break;
			}
		} else {
			switch (type){
				case T_COOKIE:  clientCookie(b, len, from, now); break;
				case T_WELCOME: clientWelcome(b, len, from, now); break;
				case T_REJECT:  clientReject(b, len, from, now); break;
				case T_DATA:    clientData(b, len, from, now); break;
				case T_UNKNOWN: clientUnknown(b, len, now); break;
				case T_PUNCH:
					//the host opened its NAT towards us, it can be reached at this address
					if (session == null && len >= 4 + CoopInvite.ID_LENGTH
							&& Arrays.equals(Arrays.copyOfRange(b, 4, 4 + CoopInvite.ID_LENGTH), invite.id)){
						if (!targets.contains(from)) targets.add(from);
						nextHello = 0;
					}
					break;
			}
		}
	}

	private static StateTree.Writer header( int type ){
		StateTree.Writer w = new StateTree.Writer(MAX_PACKET, null);
		w.writeByte(M0);
		w.writeByte(M1);
		w.writeByte(PROTOCOL);
		w.writeByte(type);
		return w;
	}

	private void reject( byte[] nonce, int reason, InetSocketAddress to, long now ){
		StateTree.Writer w = header(T_REJECT);
		w.writeBytes(nonce, 0, NONCE);
		w.writeByte(reason);
		rawSend(w.buffer(), w.length(), to, now);
	}

	//************
	//*  Host    *
	//************

	private byte[] cookieFor( InetSocketAddress from, byte[] nonce ){
		byte[] port = {(byte)(from.getPort() >> 8), (byte)from.getPort()};
		//a relay has no address, amplification isn't possible there anyway
		byte[] addr = MqttRelay.isRelay(from) ? from.getHostString().getBytes() : from.getAddress().getAddress();
		return Arrays.copyOf(NetCrypto.hmac(cookieKey, addr, port, nonce), COOKIE);
	}

	private void hostHello( byte[] b, int len, InetSocketAddress from, long now ){
		//a hello is larger than every answer to it, so the host can't amplify an attack on someone else
		if (len < HELLO_SIZE) return;
		try {
			StateTree.Reader r = new StateTree.Reader(b, 4, len - 4, null);
			byte[] inviteId = r.readBytes(CoopInvite.ID_LENGTH);
			byte[] nonce = r.readBytes(NONCE);
			byte[] cookie = r.readBytes(COOKIE);
			int version = r.readInt32();
			int pubLen = r.readByte();
			byte[] pub = r.readBytes(pubLen);

			if (version != Game.versionCode){
				reject(nonce, REASON_VERSION, from, now);
				return;
			}
			if (!Arrays.equals(inviteId, invite.id)){
				reject(nonce, REASON_INVITE, from, now);
				return;
			}
			//a sender which keeps failing is ignored for a while, the real partner isn't affected
			long[] f = authFailures.get(from.toString());
			if (f != null && now < f[2]) return;
			byte[] expected = cookieFor(from, nonce);
			if (!NetCrypto.equal(cookie, expected)){
				StateTree.Writer w = header(T_COOKIE);
				w.writeBytes(nonce, 0, NONCE);
				w.writeBytes(expected, 0, COOKIE);
				rawSend(w.buffer(), w.length(), from, now);
				return;
			}
			//a repeated hello gets the same answer
			for (Session p : pending.values()){
				if (Arrays.equals(p.nonce, nonce)){
					rawSend(p.welcome, p.welcome.length, from, now);
					return;
				}
			}
			if (pending.size() >= 8){
				Integer oldest = null;
				for (Map.Entry<Integer, Session> e : pending.entrySet()){
					if (oldest == null || e.getValue().created < pending.get(oldest).created) oldest = e.getKey();
				}
				pending.remove(oldest);
			}

			KeyPair hostKeys = NetCrypto.newKeyPair();
			byte[] hostPub = NetCrypto.encodePublic(hostKeys);
			byte[] hostNonce = NetCrypto.randomBytes(NONCE);
			int id;
			do {
				id = NetCrypto.randomInt();
			} while (id == 0 || pending.containsKey(id) || (session != null && session.id == id));

			NetCrypto.Keys keys = NetCrypto.deriveKeys(invite.secret, NetCrypto.sharedSecret(hostKeys, pub),
					transcript(inviteId, nonce, hostNonce, id, pub, hostPub));

			Session s = new Session();
			s.id = id;
			s.peer = from;
			s.nonce = nonce;
			s.created = now;
			s.sendKey = keys.hostToClient;
			s.recvKey = keys.clientToHost;
			s.sendDir = DIR_H2C;
			s.recvDir = DIR_C2H;
			s.lastRecv = now;

			StateTree.Writer w = header(T_WELCOME);
			w.writeBytes(nonce, 0, NONCE);
			w.writeInt32(id);
			w.writeBytes(hostNonce, 0, NONCE);
			w.writeByte(hostPub.length);
			w.writeBytes(hostPub, 0, hostPub.length);
			//only the real host knows the secret, so the client can't be lured into a false session
			byte[] mac = welcomeMac(w.buffer(), w.length());
			w.writeBytes(mac, 0, mac.length);
			s.welcome = w.toByteArray();
			pending.put(id, s);
			rawSend(s.welcome, s.welcome.length, from, now);
		} catch (IOException | GeneralSecurityException e){
			//broken hello, ignored
		}
	}

	private byte[] welcomeMac( byte[] b, int len ){
		return Arrays.copyOf(NetCrypto.hmac(invite.secret, "spdkoop welcome".getBytes(), Arrays.copyOf(b, len)), 16);
	}

	private static byte[] transcript( byte[] inviteId, byte[] clientNonce, byte[] hostNonce, int id, byte[] clientPub, byte[] hostPub ){
		StateTree.Writer w = new StateTree.Writer(null);
		w.writeBytes(inviteId, 0, inviteId.length);
		w.writeBytes(clientNonce, 0, clientNonce.length);
		w.writeBytes(hostNonce, 0, hostNonce.length);
		w.writeInt32(id);
		w.writeBytes(clientPub, 0, clientPub.length);
		w.writeBytes(hostPub, 0, hostPub.length);
		return w.toByteArray();
	}

	private void hostData( byte[] b, int len, InetSocketAddress from, long now ){
		if (len < DATA_HEADER + NetCrypto.TAG_LENGTH) return;
		int id = readInt(b, 4);
		Session s = session != null && session.id == id ? session : pending.get(id);
		if (s == null){
			//the client has a session the host doesn't know (e.g. after a restart), it has to connect again
			Long last = unknownReplies.get(from);
			if (last == null || now - last > 500){
				if (unknownReplies.size() > 64) unknownReplies.clear();
				unknownReplies.put(from, now);
				StateTree.Writer w = header(T_UNKNOWN);
				w.writeInt32(id);
				rawSend(w.buffer(), w.length(), from, now);
			}
			return;
		}
		byte[] plain = open(s, b, len);
		if (plain == null){
			if (s != session){
				//whoever sent this doesn't have the secret of the invite
				pending.remove(id);
				String key = from.toString();
				long[] f = authFailures.get(key);
				if (f == null || now - f[1] > AUTH_WINDOW){
					if (authFailures.size() > 256) authFailures.clear();
					f = new long[]{0, now, 0};
					authFailures.put(key, f);
				}
				if (++f[0] >= AUTH_FAILURES) f[2] = now + AUTH_WINDOW;
			}
			return;
		}
		if (s != session){
			pending.remove(id);
			s.authenticated = true;
			newSession(s);
			punchUntil = 0;
		}
		receiveData(s, plain, readUint(b, 8), from, now);
	}

	//************
	//*  Client  *
	//************

	private void startHandshake( long now ){
		try {
			clientKeys = NetCrypto.newKeyPair();
		} catch (GeneralSecurityException e){
			throw new IllegalStateException(e);
		}
		clientNonce = NetCrypto.randomBytes(NONCE);
		cookies.clear();
		handshakeStart = now;
		relayWelcome = null;
		rejectReason = REASON_NONE;
		if (session != null && !targets.contains(session.peer)) targets.add(0, session.peer);
		session = null;
		nextHello = 0;
		joinUntil = now + JOIN_TIMEOUT;
		setState(State.CONNECTING, REASON_NONE);
	}

	//a private IPv4 address or a unique local IPv6 address (fc00::/7). Relays have no address.
	static boolean isLocal( InetSocketAddress a ){
		if (MqttRelay.isRelay(a) || a.getAddress() == null) return false;
		InetAddress ip = a.getAddress();
		return ip.isSiteLocalAddress() || (ip instanceof Inet6Address && (ip.getAddress()[0] & 0xfe) == 0xfc);
	}

	private void sendHellos( long now ){
		byte[] pub = NetCrypto.encodePublic(clientKeys);
		boolean lanOnly = false;
		if (now - handshakeStart < LAN_FIRST){
			//nothing to prefer if the invite has no local address
			for (InetSocketAddress t : targets) lanOnly |= isLocal(t);
		}
		for (InetSocketAddress t : targets){
			if (lanOnly && !isLocal(t)) continue;
			StateTree.Writer w = header(T_HELLO);
			w.writeBytes(invite.id, 0, invite.id.length);
			w.writeBytes(clientNonce, 0, NONCE);
			byte[] cookie = cookies.get(t);
			w.writeBytes(cookie != null ? cookie : new byte[COOKIE], 0, COOKIE);
			w.writeInt32(Game.versionCode);
			w.writeByte(pub.length);
			w.writeBytes(pub, 0, pub.length);
			while (w.length() < HELLO_SIZE) w.writeByte(0);
			rawSend(w.buffer(), w.length(), t, now);
		}
	}

	private boolean matchesNonce( byte[] b, int len ){
		return clientNonce != null && len >= 4 + NONCE && Arrays.equals(Arrays.copyOfRange(b, 4, 4 + NONCE), clientNonce);
	}

	private void clientCookie( byte[] b, int len, InetSocketAddress from, long now ){
		if (session != null || len < 4 + NONCE + COOKIE || !matchesNonce(b, len)) return;
		cookies.put(from, Arrays.copyOfRange(b, 4 + NONCE, 4 + NONCE + COOKIE));
		if (!targets.contains(from)) targets.add(from);
		nextHello = 0;
	}

	private void clientWelcome( byte[] b, int len, InetSocketAddress from, long now ){
		if (session != null || !matchesNonce(b, len) || len < 4 + NONCE + 16) return;
		if (!NetCrypto.equal(welcomeMac(b, len - 16), Arrays.copyOfRange(b, len - 16, len))) return;
		//a direct connection is faster, it gets a moment to answer as well
		if (MqttRelay.isRelay(from) && now - handshakeStart < LAN_FIRST + RELAY_GRACE){
			if (relayWelcome == null){
				relayWelcome = Arrays.copyOf(b, len);
				relayWelcomeFrom = from;
			}
			return;
		}
		try {
			StateTree.Reader r = new StateTree.Reader(b, 4 + NONCE, len - 4 - NONCE - 16, null);
			int id = r.readInt32();
			byte[] hostNonce = r.readBytes(NONCE);
			byte[] hostPub = r.readBytes(r.readByte());
			byte[] clientPub = NetCrypto.encodePublic(clientKeys);
			NetCrypto.Keys keys = NetCrypto.deriveKeys(invite.secret, NetCrypto.sharedSecret(clientKeys, hostPub),
					transcript(invite.id, clientNonce, hostNonce, id, clientPub, hostPub));
			Session s = new Session();
			s.id = id;
			s.peer = from;
			s.created = now;
			s.sendKey = keys.clientToHost;
			s.recvKey = keys.hostToClient;
			s.sendDir = DIR_C2H;
			s.recvDir = DIR_H2C;
			s.lastRecv = now;
			newSession(s);
		} catch (IOException | GeneralSecurityException e){
			//broken welcome, ignored
		}
	}

	/**
	 * A reject can't be authenticated (the host may not know the invite). It only counts if no other
	 * address or relay leads to a session for a few seconds, so a forged one can't end the join.
	 */
	private void clientReject( byte[] b, int len, InetSocketAddress from, long now ){
		if (session != null || len < 4 + NONCE + 1 || !matchesNonce(b, len)) return;
		if (rejectReason == REASON_NONE){
			rejectReason = b[4 + NONCE] & 0xFF;
			rejectSince = now;
		}
	}

	private void clientData( byte[] b, int len, InetSocketAddress from, long now ){
		if (session == null || len < DATA_HEADER + NetCrypto.TAG_LENGTH || readInt(b, 4) != session.id) return;
		byte[] plain = open(session, b, len);
		if (plain == null) return;
		session.authenticated = true;
		receiveData(session, plain, readUint(b, 8), from, now);
	}

	private void clientUnknown( byte[] b, int len, long now ){
		if (session == null || len < 8 || readInt(b, 4) != session.id) return;
		//only believe this if the host has been silent, it isn't authenticated
		if (now - session.lastRecv > DEGRADED_AFTER){
			Net.debug("host doesn't know the session anymore, connecting again");
			startHandshake(now);
		}
	}

	//*****************
	//*  Data         *
	//*****************

	private static int readInt( byte[] b, int off ){
		return ((b[off] & 0xFF) << 24) | ((b[off+1] & 0xFF) << 16) | ((b[off+2] & 0xFF) << 8) | (b[off+3] & 0xFF);
	}

	private static long readUint( byte[] b, int off ){
		return readInt(b, off) & 0xFFFFFFFFL;
	}

	private byte[] open( Session s, byte[] b, int len ){
		long seq = readUint(b, 8);
		return NetCrypto.open(s.recvKey, s.recvDir, seq, b, DATA_HEADER, b, DATA_HEADER, len - DATA_HEADER);
	}

	private StateTree.Writer ackHeader( Session s ){
		StateTree.Writer w = new StateTree.Writer(MAX_PLAIN, null);
		w.writeInt32((int) s.recvHighest);
		w.writeInt32((int) s.recvBits);
		w.writeInt32((int) (s.recvBits >>> 32));
		return w;
	}

	private void sendData( Session s, StateTree.Writer plain, long now ){
		long seq = s.sendSeq++;
		StateTree.Writer h = header(T_DATA);
		h.writeInt32(s.id);
		h.writeInt32((int) seq);
		byte[] out = new byte[DATA_HEADER + plain.length() + NetCrypto.TAG_LENGTH];
		System.arraycopy(h.buffer(), 0, out, 0, DATA_HEADER);
		int n = NetCrypto.seal(s.sendKey, s.sendDir, seq, out, DATA_HEADER, plain.buffer(), plain.length(), out, DATA_HEADER);
		rawSend(out, DATA_HEADER + n, s.peer, now);
		s.lastSend = now;
	}

	private void receiveData( Session s, byte[] plain, long seq, InetSocketAddress from, long now ){
		//replay protection and acknowledgements: highest packet number and the 64 before it
		if (seq + 64 <= s.recvHighest) return;
		if (seq > s.recvHighest){
			long shift = seq - s.recvHighest;
			s.recvBits = shift >= 64 ? 0 : (s.recvBits << shift) | (1L << (shift - 1));
			s.recvHighest = seq;
		} else if (seq < s.recvHighest){
			long bit = 1L << (s.recvHighest - seq - 1);
			if ((s.recvBits & bit) != 0){
				//a copy: maybe the ack for it was lost. Over relays every packet arrives twice,
				//copies of pure acks must not be answered or both sides would answer forever.
				if (plain.length > ACK_HEADER) s.ackDue = true;
				return;
			}
			s.recvBits |= bit;
		} else {
			if (plain.length > ACK_HEADER) s.ackDue = true;
			return;
		}

		s.lastRecv = now;
		boolean relayed = MqttRelay.isRelay(from);
		if (!relayed) s.lastDirect = now;
		//the other device changed its address (other network), answers go there from now on.
		//A working direct path is kept, and all relays are used together anyway.
		if (!from.equals(s.peer)){
			boolean keepDirect = relayed && !MqttRelay.isRelay(s.peer) && now - s.lastDirect < DEGRADED_AFTER;
			boolean relayToRelay = relayed && MqttRelay.isRelay(s.peer);
			if (!keepDirect && !relayToRelay){
				Net.debug("peer moved to " + from);
				s.peer = from;
			}
		}

		try {
			StateTree.Reader r = new StateTree.Reader(plain, null);
			long ack = r.readInt32() & 0xFFFFFFFFL;
			long bits = (r.readInt32() & 0xFFFFFFFFL) | ((long) r.readInt32() << 32);
			acknowledge(s, ack, now, true);
			for (int i = 0; i < 64; i++){
				if ((bits & (1L << i)) != 0) acknowledge(s, ack - 1 - i, now, false);
			}
			while (r.hasMore()){
				int item = r.readByte();
				if (item == I_RELIABLE){
					int msg = (int) r.readVarint();
					boolean more = r.readByte() != 0;
					byte[] data = r.readBytes(r.readCount());
					s.ackDue = true;
					if (msg - s.nextInSeq < 0 || msg - s.nextInSeq > 4096) continue;
					In in = new In();
					in.data = data;
					in.more = more;
					s.early.put(msg, in);
					deliverReliable(s);
				} else if (item == I_UNRELIABLE){
					final byte[] data = r.readBytes(r.readCount());
					events.add(() -> listener.onUnreliable(data));
				} else if (item == I_CLOSE){
					if (isHost){
						session = null;
						setState(State.LOST, REASON_LEFT);
					} else {
						session = null;
						setState(State.CLOSED, REASON_LEFT);
					}
					return;
				} else {
					return;
				}
			}
		} catch (IOException e){
			Net.debug("broken packet " + e);
		}
	}

	private void deliverReliable( Session s ){
		In in;
		while ((in = s.early.remove(s.nextInSeq)) != null){
			s.nextInSeq++;
			if (s.assembling == null) s.assembling = new StateTree.Writer(in.data.length, null);
			s.assembling.writeBytes(in.data, 0, in.data.length);
			if (!in.more){
				final byte[] msg = s.assembling.toByteArray();
				s.assembling = null;
				events.add(() -> listener.onReliable(msg));
			}
		}
	}

	private void acknowledge( Session s, long seq, long now, boolean sample ){
		Sent sent = s.sent.remove(seq);
		if (sent == null) return;
		for (int m : sent.messages) s.unacked.remove(m);
		if (sample){
			long rtt = now - sent.time;
			//smoothed time and variation as in TCP (RFC 6298)
			s.rttvar = s.rttvar * 0.75 + Math.abs(rtt - s.srtt) * 0.25;
			s.srtt = s.srtt * 0.875 + rtt * 0.125;
			lastRtt = (int) s.srtt;
			recordRtt((int) rtt);
		}
	}

	//time until a fragment is sent again: a lost one quickly, but no copies only because a relay is slow
	private long rto( Session s, Out o ){
		long base = Math.max(80, Math.min(3000, (long)(s.srtt + Math.max(30, 4 * s.rttvar))));
		return Math.min(base << Math.min(Math.max(0, o.sends - 1), 3), 4000);
	}

	private void pump( long now ){
		while (!delayed.isEmpty() && delayed.peek().time <= now){
			DatagramPacket p = delayed.poll().packet;
			try {
				socket.send(p);
				bytesSent += p.getLength();
			} catch (IOException e){
				//lost
			}
		}

		pumpStun(now);

		if (isHost){
			pumpPunch(now);
			for (Iterator<Session> it = pending.values().iterator(); it.hasNext(); ){
				if (now - it.next().created > 30000) it.remove();
			}
		} else if (session == null && state == State.CONNECTING){
			if (relayWelcome != null && now - handshakeStart >= LAN_FIRST + RELAY_GRACE){
				byte[] w = relayWelcome;
				relayWelcome = null;
				Net.debug("no direct answer, connecting over the relay " + relayWelcomeFrom.getHostString());
				clientWelcome(w, w.length, relayWelcomeFrom, now);
			}
			if (session != null){
				//connected over the relay
			} else if (rejectReason != REASON_NONE && now - rejectSince > REJECT_GRACE){
				targets.clear();
				setState(State.REJECTED, rejectReason);
			} else if (now > joinUntil){
				setState(State.REJECTED, REASON_UNREACHABLE);
			} else if (now >= nextHello && clientKeys != null){
				//the handshake may not have started yet, the thread runs before join() is done
				nextHello = now + HELLO_INTERVAL;
				sendHellos(now);
			}
		}

		Session s = session;
		if (s == null) return;

		//connection state from the time since the last packet
		long silence = now - s.lastRecv;
		State wanted = silence < DEGRADED_AFTER ? State.CONNECTED : silence < LOST_AFTER ? State.DEGRADED : State.LOST;
		if (wanted != state && (state == State.CONNECTED || state == State.DEGRADED || state == State.LOST)){
			setState(wanted, REASON_NONE);
		}
		if (isHost && silence > SESSION_KEEP){
			session = null;
			setState(State.CLOSED, REASON_NONE);
			return;
		}

		//sends everything that is due: new and lost reliable fragments, unreliable messages, acks and keepalives
		int maxOnTheWay = MqttRelay.isRelay(s.peer) ? MAX_UNACKED_SENT_RELAY : MAX_UNACKED_SENT;
		int onTheWay = 0;
		for (Out o : s.unacked.values()){
			if (o.lastSent >= 0 && now - o.lastSent < rto(s, o)) onTheWay++;
		}
		for (int packets = 0; packets < 64; packets++){
			StateTree.Writer w = ackHeader(s);
			ArrayList<Integer> included = new ArrayList<>();
			int considered = 0;
			for (Map.Entry<Integer, Out> e : s.unacked.entrySet()){
				if (++considered > MAX_IN_FLIGHT || onTheWay >= maxOnTheWay) break;
				Out o = e.getValue();
				if (o.lastSent >= 0 && now - o.lastSent < rto(s, o)) continue;
				if (w.length() + o.data.length + 12 > MAX_PLAIN) break;
				w.writeByte(I_RELIABLE);
				w.writeVarint(e.getKey());
				w.writeByte(o.more ? 1 : 0);
				w.writeVarint(o.data.length);
				w.writeBytes(o.data, 0, o.data.length);
				o.lastSent = now;
				o.sends++;
				onTheWay++;
				included.add(e.getKey());
			}
			boolean content = !included.isEmpty();
			while (!s.unreliable.isEmpty() && w.length() + s.unreliable.peek().length + 4 <= MAX_PLAIN){
				byte[] u = s.unreliable.poll();
				w.writeByte(I_UNRELIABLE);
				w.writeVarint(u.length);
				w.writeBytes(u, 0, u.length);
				content = true;
			}
			if (!content && !s.ackDue && now - s.lastSend < KEEPALIVE) break;

			if (!included.isEmpty()){
				Sent sent = new Sent();
				sent.time = now;
				sent.messages = new int[included.size()];
				for (int i = 0; i < sent.messages.length; i++) sent.messages[i] = included.get(i);
				s.sent.put(s.sendSeq, sent);
			}
			if (TRACE) System.err.println("[TRACE] " + (isHost ? "host" : "client") + " seq " + s.sendSeq + " len " + w.length()
					+ " reliable " + included + " unacked " + s.unacked.size() + " ackDue " + s.ackDue + " via " + s.peer);
			sendData(s, w, now);
			s.ackDue = false;
			if (!content) break;
		}
		//forget packets which can't be acknowledged anymore
		if (s.sent.size() > 2048){
			for (Iterator<Long> it = s.sent.keySet().iterator(); it.hasNext(); ){
				if (it.next() < s.sendSeq - 1024) it.remove();
			}
		}
	}

	private void pumpPunch( long now ){
		if (punchTargets.isEmpty() || now > punchUntil || now < nextPunch) return;
		nextPunch = now + PUNCH_INTERVAL;
		StateTree.Writer w = header(T_PUNCH);
		w.writeBytes(invite.id, 0, invite.id.length);
		for (InetSocketAddress t : punchTargets) rawSend(w.buffer(), w.length(), t, now);
	}

	//**********
	//*  STUN  *
	//**********

	private static final int STUN_MAGIC = 0x2112A442;

	//true if this device's NAT gives every destination its own port (STUN servers disagree)
	public boolean symmetricNat(){
		return symmetricNat;
	}

	//name lookup in its own thread, it can take long without network
	private void resolveStunServers(){
		stunLookupRunning = true;
		Thread t = new Thread(){
			@Override
			public void run() {
				ArrayList<InetSocketAddress> found = new ArrayList<>();
				for (String s : STUN_SERVERS){
					try {
						int colon = s.lastIndexOf(':');
						int port = Integer.parseInt(s.substring(colon + 1));
						InetAddress v4 = null, v6 = null;
						for (InetAddress a : InetAddress.getAllByName(s.substring(0, colon))){
							if (a instanceof Inet4Address && v4 == null) v4 = a;
							else if (a instanceof Inet6Address && v6 == null) v6 = a;
						}
						//IPv4 finds the address behind the router. IPv6 is used too: some mobile
						//networks only have IPv6, and it confirms the public IPv6 address.
						if (v4 != null) found.add(new InetSocketAddress(v4, port));
						if (v6 != null) found.add(new InetSocketAddress(v6, port));
					} catch (Exception e){
						//server unknown or no internet
					}
				}
				synchronized (lock){
					if (!found.isEmpty()){
						stunServers.clear();
						stunServers.addAll(found);
						stunMappings.clear();
						nextStun = 0;
					}
					nextStunLookup = System.currentTimeMillis() + (found.isEmpty() ? STUN_LOOKUP_RETRY : STUN_LOOKUP_REFRESH);
					stunLookupRunning = false;
				}
			}
		};
		t.setName("Coop STUN Lookup");
		t.setDaemon(true);
		t.start();
	}

	private void pumpStun( long now ){
		if (!stunLookupRunning && now >= nextStunLookup){
			nextStunLookup = Long.MAX_VALUE;
			resolveStunServers();
		}
		if (stunServers.isEmpty() || now < nextStun) return;
		//the mapping only has to be kept alive until the partner is connected
		if (session != null && session.authenticated && publicCandidate != null) return;
		nextStun = now + (publicCandidate == null ? STUN_RETRY : STUN_INTERVAL);
		byte[] transaction = NetCrypto.randomBytes(12);
		stunTransactions.addLast(transaction);
		while (stunTransactions.size() > STUN_TRANSACTIONS) stunTransactions.removeFirst();
		StateTree.Writer w = new StateTree.Writer(20, null);
		w.writeByte(0);
		w.writeByte(1);
		w.writeByte(0);
		w.writeByte(0);
		w.writeInt32(STUN_MAGIC);
		w.writeBytes(transaction, 0, 12);
		for (InetSocketAddress server : stunServers) rawSend(w.buffer(), w.length(), server, now);
	}

	private boolean isStun( byte[] b, int len ){
		return len >= 20 && (b[0] & 0xC0) == 0 && readInt(b, 4) == STUN_MAGIC;
	}

	private void handleStun( byte[] b, int len, InetSocketAddress from ){
		if (b[0] != 0x01 || b[1] != 0x01) return;
		byte[] transaction = Arrays.copyOfRange(b, 8, 20);
		boolean ours = false;
		for (byte[] t : stunTransactions) if (Arrays.equals(t, transaction)) ours = true;
		if (!ours) return;

		String mapped = null;
		int pos = 20;
		while (pos + 4 <= len){
			int type = ((b[pos] & 0xFF) << 8) | (b[pos+1] & 0xFF);
			int alen = ((b[pos+2] & 0xFF) << 8) | (b[pos+3] & 0xFF);
			int v = pos + 4;
			if (v + alen > len) return;
			if ((type == 0x0020 || type == 0x0001) && alen >= 8){
				boolean xor = type == 0x0020;
				int family = b[v+1];
				int port = ((b[v+2] & 0xFF) << 8) | (b[v+3] & 0xFF);
				int addrLen = family == 0x01 ? 4 : family == 0x02 ? 16 : 0;
				if (addrLen > 0 && alen >= 4 + addrLen){
					byte[] addr = Arrays.copyOfRange(b, v+4, v+4+addrLen);
					if (xor){
						//IPv4 with the magic cookie, IPv6 with the cookie and the transaction id
						port ^= STUN_MAGIC >>> 16;
						for (int i = 0; i < addrLen; i++){
							addr[i] ^= i < 4 ? (byte)(STUN_MAGIC >>> (24 - 8*i)) : transaction[i - 4];
						}
					}
					try {
						mapped = CoopInvite.format(InetAddress.getByAddress(addr), port);
					} catch (IOException e){
						//not an address
					}
					if (xor) break;
				}
			}
			pos = v + ((alen + 3) & ~3);
		}
		if (mapped == null) return;

		stunMappings.put(from, mapped);
		//the IPv4 address behind the router matters most, IPv6 is used if there is nothing else
		String v4 = null, v6 = null;
		boolean disagree = false;
		for (String m : stunMappings.values()){
			if (m.startsWith("[")){
				if (v6 == null) v6 = m;
			} else if (v4 == null){
				v4 = m;
			} else if (!v4.equals(m)){
				disagree = true;
			}
		}
		symmetricNat = disagree;
		String found = v4 != null ? v4 : v6;
		if (found != null && !found.equals(publicCandidate)){
			Net.debug("public address " + found + (disagree ? " (servers disagree, symmetric NAT)" : ""));
			publicCandidate = found;
		}
	}
}
