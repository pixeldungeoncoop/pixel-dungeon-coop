/*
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

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.net.DatagramSocket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Host and client in one process over localhost, with simulated packet loss and delay.
 */
public class NetLinkTest {

	private static class Collector implements NetLink.Listener {
		final LinkedBlockingQueue<Integer> sessions = new LinkedBlockingQueue<>();
		final LinkedBlockingQueue<NetLink.State> states = new LinkedBlockingQueue<>();
		final LinkedBlockingQueue<Integer> reasons = new LinkedBlockingQueue<>();
		final LinkedBlockingQueue<byte[]> reliable = new LinkedBlockingQueue<>();
		volatile int generation = -1;

		@Override
		public void onSession( int gen ) {
			generation = gen;
			sessions.add(gen);
		}

		@Override
		public void onState( NetLink.State state, int reason ) {
			states.add(state);
			reasons.add(reason);
		}

		@Override
		public void onReliable( byte[] data ) {
			reliable.add(data);
		}

		@Override
		public void onUnreliable( byte[] data ) {
		}

		NetLink.State waitFor( NetLink.State wanted, long ms ) throws InterruptedException {
			long end = System.currentTimeMillis() + ms;
			while (System.currentTimeMillis() < end){
				NetLink.State s = states.poll(50, TimeUnit.MILLISECONDS);
				if (s == wanted) return s;
			}
			return null;
		}
	}

	private final ArrayList<NetLink> links = new ArrayList<>();
	private int port;

	@Before
	public void setUp() throws Exception {
		Game.version = "test-INDEV";
		Game.versionCode = 922;
		NetLink.simLoss = 0;
		NetLink.simDelay = 0;
		DatagramSocket probe = new DatagramSocket(0);
		port = probe.getLocalPort();
		probe.close();
	}

	@After
	public void tearDown(){
		NetLink.simLoss = 0;
		NetLink.simDelay = 0;
		for (NetLink l : links) l.close();
	}

	private static CoopInvite invite( byte[] id, byte[] secret, String... candidates ){
		StateTree.Writer w = new StateTree.Writer(null);
		w.writeByte(1);
		w.writeVarint(NetLink.PROTOCOL);
		w.writeVarint(Game.versionCode);
		w.writeBytes(id, 0, id.length);
		w.writeBytes(secret, 0, secret.length);
		w.writeVarint(candidates.length);
		for (String c : candidates) w.writeString(c);
		return CoopInvite.decode(CoopInvite.INVITE_PREFIX + CoopInvite.Base64Url.encode(w.toByteArray()));
	}

	private final byte[] id = NetCrypto.randomBytes(CoopInvite.ID_LENGTH);
	private final byte[] secret = NetCrypto.randomBytes(CoopInvite.SECRET_LENGTH);

	private NetLink host( Collector c ) throws Exception {
		NetLink l = NetLink.host(port, invite(id, secret, "127.0.0.1:" + port), c);
		links.add(l);
		return l;
	}

	private NetLink client( CoopInvite inv, Collector c ) throws Exception {
		NetLink l = NetLink.join(inv, c);
		links.add(l);
		return l;
	}

	private static byte[] message( Random rnd, int i ){
		//mostly small, sometimes as large as a keyframe
		int size = rnd.nextInt(10) == 0 ? 20000 + rnd.nextInt(30000) : 1 + rnd.nextInt(300);
		byte[] b = new byte[size];
		rnd.nextBytes(b);
		b[0] = (byte) i;
		return b;
	}

	private void exchange( NetLink a, Collector ca, NetLink b, Collector cb, int count, long timeoutMs ) throws Exception {
		Random rnd = new Random(42);
		ArrayList<byte[]> toB = new ArrayList<>(), toA = new ArrayList<>();
		for (int i = 0; i < count; i++){
			byte[] m1 = message(rnd, i), m2 = message(rnd, i);
			toB.add(m1);
			toA.add(m2);
			assertTrue(a.sendReliable(m1, ca.generation));
			assertTrue(b.sendReliable(m2, cb.generation));
		}
		for (int i = 0; i < count; i++){
			byte[] got = cb.reliable.poll(timeoutMs, TimeUnit.MILLISECONDS);
			assertNotNull("message " + i + " to b", got);
			assertArrayEquals("message " + i + " to b in order", toB.get(i), got);
			got = ca.reliable.poll(timeoutMs, TimeUnit.MILLISECONDS);
			assertNotNull("message " + i + " to a", got);
			assertArrayEquals("message " + i + " to a in order", toA.get(i), got);
		}
	}

	@Test
	public void connectsAndDeliversInOrder() throws Exception {
		Collector ch = new Collector(), cc = new Collector();
		NetLink h = host(ch);
		NetLink c = client(invite(id, secret, "127.0.0.1:" + port), cc);
		assertNotNull("client session", cc.sessions.poll(5, TimeUnit.SECONDS));
		//the host only accepts the session with the client's first valid packet
		c.sendReliable(new byte[]{1}, cc.generation);
		assertNotNull("host session", ch.sessions.poll(5, TimeUnit.SECONDS));
		assertArrayEquals(new byte[]{1}, ch.reliable.poll(5, TimeUnit.SECONDS));
		exchange(h, ch, c, cc, 50, 5000);
	}

	@Test
	public void survivesLossAndDelay() throws Exception {
		Collector ch = new Collector(), cc = new Collector();
		NetLink h = host(ch);
		NetLink.simLoss = 20;
		NetLink.simDelay = 80;
		NetLink c = client(invite(id, secret, "127.0.0.1:" + port), cc);
		assertNotNull("client session", cc.sessions.poll(20, TimeUnit.SECONDS));
		c.sendReliable(new byte[]{1}, cc.generation);
		assertNotNull("host session", ch.sessions.poll(20, TimeUnit.SECONDS));
		ch.reliable.poll(20, TimeUnit.SECONDS);
		long start = System.currentTimeMillis();
		exchange(h, ch, c, cc, 100, 30000);
		System.out.println("100 messages each way with 20% loss per direction and 80 ms delay: "
				+ (System.currentTimeMillis() - start) + " ms, client rtt " + c.rtt() + " ms");
	}

	@Test
	public void wrongInviteIsRejected() throws Exception {
		Collector ch = new Collector(), cc = new Collector();
		host(ch);
		client(invite(NetCrypto.randomBytes(CoopInvite.ID_LENGTH), secret, "127.0.0.1:" + port), cc);
		//a reject only counts after a few seconds without any other answer
		assertEquals(NetLink.State.REJECTED, cc.waitFor(NetLink.State.REJECTED, 10000));
		Integer reason;
		do {
			reason = cc.reasons.poll(1, TimeUnit.SECONDS);
		} while (reason != null && reason != NetLink.REASON_INVITE);
		assertEquals(Integer.valueOf(NetLink.REASON_INVITE), reason);
	}

	@Test
	public void wrongSecretNeverConnects() throws Exception {
		Collector ch = new Collector(), cc = new Collector();
		host(ch);
		client(invite(id, NetCrypto.randomBytes(CoopInvite.SECRET_LENGTH), "127.0.0.1:" + port), cc);
		//the welcome is signed with the secret, a client without it doesn't even get a session
		assertNull(cc.sessions.poll(4, TimeUnit.SECONDS));
		assertNull(ch.sessions.poll(100, TimeUnit.MILLISECONDS));
	}

	@Test
	public void clientReconnectsAfterHostRestart() throws Exception {
		Collector ch = new Collector(), cc = new Collector();
		NetLink h = host(ch);
		NetLink c = client(invite(id, secret, "127.0.0.1:" + port), cc);
		assertNotNull(cc.sessions.poll(5, TimeUnit.SECONDS));
		c.sendReliable(new byte[]{1}, cc.generation);
		assertNotNull(ch.sessions.poll(5, TimeUnit.SECONDS));

		//the host app crashes and is started again: a new link on the same port, the old session is unknown there
		h.close(false);
		links.remove(h);
		Thread.sleep(200);
		Collector ch2 = new Collector();
		NetLink h2 = host(ch2);

		//the client notices after a few seconds of silence and connects again by itself
		assertNotNull("new client session", cc.sessions.poll(15, TimeUnit.SECONDS));
		c.sendReliable(new byte[]{7}, cc.generation);
		assertNotNull("new host session", ch2.sessions.poll(5, TimeUnit.SECONDS));
		assertArrayEquals(new byte[]{7}, ch2.reliable.poll(5, TimeUnit.SECONDS));
		exchange(h2, ch2, c, cc, 10, 5000);
	}

	@Test
	public void hostLeavingIsNoticed() throws Exception {
		Collector ch = new Collector(), cc = new Collector();
		NetLink h = host(ch);
		NetLink c = client(invite(id, secret, "127.0.0.1:" + port), cc);
		assertNotNull(cc.sessions.poll(5, TimeUnit.SECONDS));
		c.sendReliable(new byte[]{1}, cc.generation);
		assertNotNull(ch.sessions.poll(5, TimeUnit.SECONDS));
		Thread.sleep(200);
		h.close();
		links.remove(h);
		assertEquals(NetLink.State.CLOSED, cc.waitFor(NetLink.State.CLOSED, 3000));
	}

	@Test
	public void closingIsNoticed() throws Exception {
		Collector ch = new Collector(), cc = new Collector();
		host(ch);
		NetLink c = client(invite(id, secret, "127.0.0.1:" + port), cc);
		assertNotNull(cc.sessions.poll(5, TimeUnit.SECONDS));
		c.sendReliable(new byte[]{1}, cc.generation);
		assertNotNull(ch.sessions.poll(5, TimeUnit.SECONDS));
		Thread.sleep(200);
		c.close();
		links.remove(c);
		assertEquals(NetLink.State.LOST, ch.waitFor(NetLink.State.LOST, 3000));
	}

	//needs internet: host and client only meet over the public MQTT brokers
	@Test
	public void connectsOverRelayOnly() throws Exception {
		Collector ch = new Collector(), cc = new Collector();
		NetLink h = host(ch);
		//the invite contains no address at all, like a host behind a NAT which can't be opened
		NetLink c = client(invite(id, secret), cc);
		long until = System.currentTimeMillis() + 15000;
		while ((h.relaysConnected() == 0 || c.relaysConnected() == 0) && System.currentTimeMillis() < until){
			Thread.sleep(100);
		}
		org.junit.Assume.assumeTrue("no public MQTT broker reachable", h.relaysConnected() > 0 && c.relaysConnected() > 0);

		assertNotNull("client session over relay", cc.sessions.poll(20, TimeUnit.SECONDS));
		assertTrue(c.viaRelay());
		c.sendReliable(new byte[]{1}, cc.generation);
		assertNotNull("host session over relay", ch.sessions.poll(20, TimeUnit.SECONDS));
		assertArrayEquals(new byte[]{1}, ch.reliable.poll(10, TimeUnit.SECONDS));
		assertTrue(h.viaRelay());
		long start = System.currentTimeMillis();
		exchange(h, ch, c, cc, 20, 20000);
		System.out.println("relay: 20 messages each way (some 50 KB) in " + (System.currentTimeMillis() - start)
				+ " ms, rtt " + c.rtt() + " ms, relays " + h.relaysConnected() + "/" + c.relaysConnected());

		//no endless acknowledgements of copies: once everything is acknowledged, the connection is
		//quiet apart from keepalives (2 per second, each about 60 bytes in its envelope)
		Thread.sleep(3000);
		long sent = c.bytesSent() + h.bytesSent();
		Thread.sleep(4000);
		long idle = c.bytesSent() + h.bytesSent() - sent;
		System.out.println("relay idle traffic in 4 s: " + idle + " bytes");
		assertTrue("idle traffic " + idle, idle < 4000);
	}

	//someone who sees the hello (e.g. on the network) sends a forged reject and welcome
	@Test
	public void forgedAnswersDontStopTheJoin() throws Exception {
		Collector ch = new Collector(), cc = new Collector();
		host(ch);
		DatagramSocket fake = new DatagramSocket(0);
		try {
			fake.setSoTimeout(5000);
			NetLink c = client(invite(id, secret, "127.0.0.1:" + fake.getLocalPort(), "127.0.0.1:" + port), cc);

			byte[] buf = new byte[2048];
			java.net.DatagramPacket p = new java.net.DatagramPacket(buf, buf.length);
			fake.receive(p);
			byte[] nonce = Arrays.copyOfRange(buf, 12, 28);

			StateTree.Writer reject = new StateTree.Writer(null);
			reject.writeBytes(new byte[]{'S', 'K', (byte) NetLink.PROTOCOL, 4}, 0, 4);
			reject.writeBytes(nonce, 0, 16);
			reject.writeByte(NetLink.REASON_INVITE);
			fake.send(new java.net.DatagramPacket(reject.toByteArray(), reject.length(), p.getSocketAddress()));

			byte[] pub = NetCrypto.encodePublic(NetCrypto.newKeyPair());
			StateTree.Writer welcome = new StateTree.Writer(null);
			welcome.writeBytes(new byte[]{'S', 'K', (byte) NetLink.PROTOCOL, 3}, 0, 4);
			welcome.writeBytes(nonce, 0, 16);
			welcome.writeInt32(12345);
			welcome.writeBytes(NetCrypto.randomBytes(16), 0, 16);
			welcome.writeByte(pub.length);
			welcome.writeBytes(pub, 0, pub.length);
			welcome.writeBytes(NetCrypto.randomBytes(16), 0, 16);
			fake.send(new java.net.DatagramPacket(welcome.toByteArray(), welcome.length(), p.getSocketAddress()));

			//the real host still wins
			assertNotNull("client session", cc.sessions.poll(5, TimeUnit.SECONDS));
			c.sendReliable(new byte[]{9}, cc.generation);
			assertNotNull("host session", ch.sessions.poll(5, TimeUnit.SECONDS));
			assertArrayEquals(new byte[]{9}, ch.reliable.poll(5, TimeUnit.SECONDS));
			Thread.sleep(4500);
			assertEquals(NetLink.State.CONNECTED, c.state());
		} finally {
			fake.close();
		}
	}

	@Test
	public void relayEnvelopes(){
		byte[] key = NetCrypto.randomBytes(16);
		byte[] packet = NetCrypto.randomBytes(300);
		byte[] env = NetCrypto.sealEnvelope(key, packet, packet.length);
		assertArrayEquals(packet, NetCrypto.openEnvelope(key, env));
		//changed or foreign envelopes are dropped
		env[40] ^= 1;
		assertNull(NetCrypto.openEnvelope(key, env));
		assertNull(NetCrypto.openEnvelope(NetCrypto.randomBytes(16), NetCrypto.sealEnvelope(key, packet, packet.length)));
	}

	//brokers only by name over TLS: no fixed addresses, no unencrypted MQTT
	@Test
	public void brokersAreTlsUrlsByName(){
		for (String url : MqttRelay.DEFAULT_BROKERS){
			assertEquals(url, MqttRelay.normalizeUrl(url));
		}
		assertEquals("mqtts://broker.example.org:8883", MqttRelay.normalizeUrl(" Broker.Example.org "));
		assertEquals("mqtts://broker.example.org:8884", MqttRelay.normalizeUrl("broker.example.org:8884"));
		assertEquals("mqtts://broker.example.org:8883", MqttRelay.normalizeUrl("mqtts://broker.example.org/"));
		for (String bad : new String[]{"mqtt://broker.hivemq.com:1883", "1.2.3.4", "mqtts://1.2.3.4:8883",
				"[::1]:8883", "localhost", "mqtts://user:pw@broker.example.org", "broker.example.org/topic",
				"https://broker.example.org", "mqtts://:8883", "broker.example.org:99999", "", "a b.org"}){
			assertNull(bad, MqttRelay.normalizeUrl(bad));
			try {
				MqttRelay.forUrl(bad, "a", "b", null);
				fail("accepted " + bad);
			} catch (IllegalArgumentException expected){
				//fine
			}
		}
		//doubles and invalid entries are dropped, at most MAX_BROKERS remain
		java.util.ArrayList<String> many = new java.util.ArrayList<>();
		many.add("broker.example.org");
		many.add("mqtts://broker.example.org:8883");
		many.add("mqtt://plain.example.org");
		for (int i = 0; i < 20; i++) many.add("b" + i + ".example.org");
		java.util.ArrayList<String> n = MqttRelay.normalizeAll(many);
		assertEquals(MqttRelay.MAX_BROKERS, n.size());
		assertEquals("mqtts://broker.example.org:8883", n.get(0));
		assertEquals("mqtts://b0.example.org:8883", n.get(1));
	}

	//the host's brokers travel with the invite, older invites without them still work
	@Test
	public void inviteCarriesBrokers(){
		java.util.ArrayList<String> brokers = new java.util.ArrayList<>();
		brokers.add("mqtts://relay.example.org:8884");
		brokers.add("mqtt://plain.example.org");
		CoopInvite inv = CoopInvite.decode(invite(id, secret, "192.168.1.5:47123").encode());
		assertNotNull(inv);
		assertTrue(inv.brokers.isEmpty());

		StateTree.Writer w = new StateTree.Writer(null);
		w.writeByte(1);
		w.writeVarint(NetLink.PROTOCOL);
		w.writeVarint(Game.versionCode);
		w.writeBytes(id, 0, id.length);
		w.writeBytes(secret, 0, secret.length);
		w.writeVarint(1);
		w.writeString("192.168.1.5:47123");
		w.writeVarint(brokers.size());
		for (String b : brokers) w.writeString(b);
		CoopInvite withBrokers = CoopInvite.decode(CoopInvite.INVITE_PREFIX + CoopInvite.Base64Url.encode(w.toByteArray()));
		assertNotNull(withBrokers);
		assertEquals(1, withBrokers.brokers.size());
		assertEquals("mqtts://relay.example.org:8884", withBrokers.brokers.get(0));
		CoopInvite again = CoopInvite.decode(withBrokers.encode());
		assertEquals(withBrokers.brokers, again.brokers);
		assertEquals(withBrokers.candidates, again.candidates);
	}

	@Test
	public void inviteRoundTrip(){
		CoopInvite inv = invite(id, secret, "192.168.1.5:47123", "[fd7a:115c::1]:47123", "84.12.3.4:50000");
		assertNotNull(inv);
		CoopInvite copy = CoopInvite.decode("Hello!\n\n" + inv.encode() + "\nmore text");
		assertNotNull(copy);
		assertArrayEquals(id, copy.id);
		assertArrayEquals(secret, copy.secret);
		assertEquals(inv.candidates, copy.candidates);
		assertNotNull(CoopInvite.parse("[fd7a:115c::1]:47123"));
		assertNull(CoopInvite.parse("example.com:47123"));

		ArrayList<String> mine = new ArrayList<>(Arrays.asList("10.0.0.2:4000", "93.1.2.3:4000"));
		String answer = inv.encodeAnswer(mine);
		assertEquals(mine, copy.decodeAnswer("text " + answer));
		//an old answer (e.g. opened again later) simply does nothing
		assertNull(copy.decodeAnswer(inv.encodeAnswer(mine, System.currentTimeMillis() - CoopInvite.ANSWER_MAX_AGE - 60000)));
		//an answer signed with another secret is ignored
		CoopInvite other = invite(id, NetCrypto.randomBytes(CoopInvite.SECRET_LENGTH));
		assertNull(other.decodeAnswer(answer));
	}
}
