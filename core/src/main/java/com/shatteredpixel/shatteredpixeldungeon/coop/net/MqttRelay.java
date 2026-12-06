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
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.util.LinkedHashSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * A relay over a public MQTT broker, for when the devices can't reach each other directly
 * (docs/networking.md, 4.5). No account is needed.
 *
 * The broker only forwards the packets of NetLink, which are already encrypted and authenticated.
 * The topics are derived from the secret of the invite, so nobody else can find them.
 * Only MQTT 3.1.1 with QoS 0 is used: lost packets are sent again by NetLink anyway.
 */
public class MqttRelay {

	/**
	 * Built-in public brokers which accept anonymous clients. The player can change the list in the
	 * coop menu (WndCoopBrokers), all brokers of the list are used at the same time.
	 * Only by name, never by a fixed address: the operators may move their brokers at any time.
	 * mqtts = MQTT over TLS, the certificate is checked against the name.
	 */
	public static final String[] DEFAULT_BROKERS = {
			"mqtts://broker.hivemq.com:8883",
			"mqtts://broker.emqx.io:8883",
			//port 8886: TLS with a certificate of a public CA, no login
			"mqtts://test.mosquitto.org:8886"
	};

	//every broker is a connection and a thread, and every packet goes over all of them
	public static final int MAX_BROKERS = 8;
	public static final int DEFAULT_PORT = 8883;

	private static final Pattern HOST_NAME = Pattern.compile(
			"(?=.{1,253}$)([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]([a-z0-9-]{0,61}[a-z0-9])?");

	/**
	 * The canonical form "mqtts://name:port" of a broker the player typed, e.g. "broker.example.org",
	 * "broker.example.org:8884" or "mqtts://broker.example.org". Null if it isn't a TLS broker by name:
	 * plain mqtt:// would show the topics to everyone on the way, and a certificate is issued for a name.
	 */
	public static String normalizeUrl( String text ){
		if (text == null) return null;
		String t = text.trim().toLowerCase(java.util.Locale.ROOT);
		if (!t.contains("://")) t = "mqtts://" + t;
		try {
			URI uri = new URI(t);
			String host = uri.getHost();
			if (!"mqtts".equals(uri.getScheme()) || host == null || uri.getUserInfo() != null) return null;
			String path = uri.getRawPath();
			if ((path != null && !path.isEmpty() && !path.equals("/")) || uri.getRawQuery() != null || uri.getRawFragment() != null) return null;
			if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
			if (!HOST_NAME.matcher(host).matches()) return null;
			int port = uri.getPort() > 0 ? uri.getPort() : DEFAULT_PORT;
			if (port > 65535) return null;
			return "mqtts://" + host + ":" + port;
		} catch (URISyntaxException e){
			return null;
		}
	}

	//the canonical URLs of a list, without invalid entries and doubles, at most MAX_BROKERS
	public static ArrayList<String> normalizeAll( Iterable<String> urls ){
		LinkedHashSet<String> result = new LinkedHashSet<>();
		for (String u : urls){
			String n = normalizeUrl(u);
			if (n != null && result.size() < MAX_BROKERS) result.add(n);
		}
		return new ArrayList<>(result);
	}

	//the brokers this device uses: the player's list, or the built-in ones if it was never changed
	public static ArrayList<String> configured(){
		String saved;
		try {
			saved = SPDSettings.coopBrokers();
		} catch (RuntimeException e){
			//no settings (e.g. in unit tests)
			saved = null;
		}
		if (saved == null) return normalizeAll(java.util.Arrays.asList(DEFAULT_BROKERS));
		return normalizeAll(java.util.Arrays.asList(saved.split("\n")));
	}

	public static void saveConfigured( ArrayList<String> urls ){
		StringBuilder sb = new StringBuilder();
		for (String u : normalizeAll(urls)) sb.append(sb.length() > 0 ? "\n" : "").append(u);
		SPDSettings.coopBrokers(sb.toString());
	}

	//a relay for the broker of a URL as accepted by normalizeUrl
	public static MqttRelay forUrl( String url, String subscribeTopic, String publishTopic, Sink sink ){
		String n = normalizeUrl(url);
		if (n == null) throw new IllegalArgumentException("not an mqtts:// URL of a broker name: " + url);
		URI uri = URI.create(n);
		return new MqttRelay(uri.getHost(), uri.getPort(), subscribeTopic, publishTopic, sink);
	}

	//DNS over HTTPS, addressed by IP so that it works when the normal name resolution doesn't
	private static final String[] DOH_URLS = {
			"https://1.1.1.1/dns-query?type=A&name=",
			"https://8.8.8.8/resolve?type=A&name="
	};

	public interface Sink {
		//called on the relay's reader thread
		void received( MqttRelay relay, byte[] data );
	}

	private static final int KEEPALIVE_SECONDS = 30;
	private static final int MAX_PACKET = 64 * 1024;

	public final String host;
	private final int port;
	//stands for this relay wherever NetLink expects an address
	public final InetSocketAddress address;

	private final String subscribeTopic;
	private final String publishTopic;
	private final Sink sink;

	private volatile boolean running = true;
	private volatile boolean connected = false;
	private volatile Socket socket;
	private final LinkedBlockingQueue<byte[]> outbox = new LinkedBlockingQueue<>();

	public MqttRelay( String host, int port, String subscribeTopic, String publishTopic, Sink sink ){
		this.host = host;
		this.port = port;
		this.address = InetSocketAddress.createUnresolved("relay." + host, port);
		this.subscribeTopic = subscribeTopic;
		this.publishTopic = publishTopic;
		this.sink = sink;

		Thread t = new Thread(){
			@Override
			public void run() {
				connectLoop();
			}
		};
		t.setName("Coop Relay " + host);
		t.setDaemon(true);
		t.start();
	}

	public static boolean isRelay( InetSocketAddress a ){
		return a != null && a.isUnresolved() && a.getHostString().startsWith("relay.");
	}

	public boolean connected(){
		return connected;
	}

	//queues a packet for the partner, dropped while the broker isn't connected
	public void send( byte[] data ){
		if (!connected || outbox.size() > 256) return;
		outbox.add(publish(publishTopic, data));
	}

	public void close(){
		running = false;
		connected = false;
		Socket s = socket;
		if (s != null) try { s.close(); } catch (IOException e) { /* ignored */ }
	}

	private void connectLoop(){
		long wait = 1000;
		while (running){
			try {
				Socket s = open();
				socket = s;
				OutputStream out = s.getOutputStream();
				InputStream in = s.getInputStream();

				out.write(connect());
				out.flush();
				int[] header = readHeader(in);
				byte[] connack = readFully(in, header[1]);
				if (header[0] != 0x20 || connack.length < 2 || connack[1] != 0){
					throw new IOException("broker refused the connection");
				}
				out.write(subscribe(subscribeTopic));
				out.flush();

				outbox.clear();
				connected = true;
				wait = 1000;
				Net.debug("relay connected: " + host);

				Thread writer = startWriter(s, out);
				readLoop(in);
				writer.interrupt();
			} catch (IOException e){
				if (running) Net.debug("relay " + host + ": " + e);
			}
			connected = false;
			Socket s = socket;
			if (s != null) try { s.close(); } catch (IOException e) { /* ignored */ }
			if (!running) break;
			try {
				Thread.sleep(wait);
			} catch (InterruptedException e) {
				break;
			}
			wait = Math.min(wait * 2, 15000);
		}
	}

	/**
	 * Tries all addresses of the broker, IPv4 first. A broker can publish IPv6 addresses which refuse
	 * the connection (broker.hivemq.com does), and Android tries IPv6 first, unlike Java on desktops.
	 */
	private Socket connectAny() throws IOException {
		InetAddress[] all = resolve();
		ArrayList<InetAddress> addresses = new ArrayList<>();
		for (InetAddress a : all) if (a instanceof Inet4Address) addresses.add(a);
		for (InetAddress a : all) if (!(a instanceof Inet4Address)) addresses.add(a);
		IOException last = new IOException("no address for " + host);
		for (InetAddress a : addresses){
			Socket raw = new Socket();
			try {
				raw.connect(new InetSocketAddress(a, port), 5000);
				return raw;
			} catch (IOException e){
				last = e;
				try { raw.close(); } catch (IOException ignored) { /* ignored */ }
			}
		}
		throw last;
	}

	//the broker's addresses: from DNS, else from DNS over HTTPS, else the ones DNS gave last time
	private InetAddress[] resolve() throws IOException {
		try {
			InetAddress[] found = InetAddress.getAllByName(host);
			StringBuilder sb = new StringBuilder();
			for (InetAddress a : found) sb.append(sb.length() > 0 ? "," : "").append(a.getHostAddress());
			rememberAddresses(sb.toString());
			return found;
		} catch (UnknownHostException e){
			//some networks or DNS filters don't resolve the brokers (log of 14.11.2026)
			LinkedHashSet<String> known = new LinkedHashSet<>(lookupOverHttps());
			for (String a : rememberedAddresses().split(",")){
				if (!a.isEmpty()) known.add(a);
			}
			if (known.isEmpty()) throw e;
			Net.debug("relay " + host + ": name not resolved, trying " + known);
			ArrayList<InetAddress> result = new ArrayList<>();
			for (String a : known) result.add(InetAddress.getByName(a));
			return result.toArray(new InetAddress[0]);
		}
	}

	private static final Pattern DOH_ADDRESS = Pattern.compile("\"data\"\\s*:\\s*\"(\\d{1,3}(?:\\.\\d{1,3}){3})\"");

	//the broker's IPv4 addresses from a DNS over HTTPS service, empty if none answers
	private ArrayList<String> lookupOverHttps(){
		ArrayList<String> found = new ArrayList<>();
		for (String url : DOH_URLS){
			HttpURLConnection c = null;
			try {
				c = (HttpURLConnection) new URL(url + host).openConnection();
				c.setConnectTimeout(4000);
				c.setReadTimeout(4000);
				c.setRequestProperty("Accept", "application/dns-json");
				if (c.getResponseCode() != 200) continue;
				StringBuilder body = new StringBuilder();
				try (InputStream in = c.getInputStream()){
					byte[] buf = new byte[4096];
					int n;
					while ((n = in.read(buf)) > 0 && body.length() < 65536) body.append(new String(buf, 0, n, "UTF-8"));
				}
				Matcher m = DOH_ADDRESS.matcher(body);
				while (m.find()) found.add(m.group(1));
				if (!found.isEmpty()){
					Net.debug("relay " + host + ": resolved over https " + found);
					return found;
				}
			} catch (IOException | RuntimeException ex){
				Net.debug("relay " + host + ": " + url.substring(0, url.indexOf('/', 8)) + " " + ex);
			} finally {
				if (c != null) c.disconnect();
			}
		}
		return found;
	}

	//the settings are only an aid, they must never stop the relay (e.g. no settings in unit tests)
	private void rememberAddresses( String addresses ){
		try {
			if (!addresses.equals(SPDSettings.coopRelayAddresses(host))) SPDSettings.coopRelayAddresses(host, addresses);
		} catch (RuntimeException e){
			//not available
		}
	}

	private String rememberedAddresses(){
		try {
			return SPDSettings.coopRelayAddresses(host);
		} catch (RuntimeException e){
			return "";
		}
	}

	private Socket open() throws IOException {
		Socket raw = connectAny();
		raw.setTcpNoDelay(true);
		raw.setSoTimeout((KEEPALIVE_SECONDS + 15) * 1000);
		//with the host name, so that the broker knows which certificate to send (SNI)
		SSLSocket s = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(raw, host, port, true);

		//SSLSocket doesn't check the name in the certificate by itself. Java and Android 7+ can do that
		//during the handshake, older Android versions only offer the verifier of HttpsURLConnection.
		boolean checked = false;
		try {
			SSLParameters params = s.getSSLParameters();
			params.setEndpointIdentificationAlgorithm("HTTPS");
			s.setSSLParameters(params);
			checked = true;
		} catch (NoSuchMethodError | RuntimeException e){
			//not available on this device
		}
		s.startHandshake();
		if (!checked && !HttpsURLConnection.getDefaultHostnameVerifier().verify(host, s.getSession())){
			s.close();
			throw new IOException("certificate doesn't match " + host);
		}
		return s;
	}

	private Thread startWriter( final Socket s, final OutputStream out ){
		Thread t = new Thread(){
			@Override
			public void run() {
				byte[] ping = {(byte) 0xC0, 0};
				long lastPing = System.currentTimeMillis();
				try {
					while (running && !s.isClosed()){
						byte[] msg = outbox.poll(KEEPALIVE_SECONDS / 2, TimeUnit.SECONDS);
						//a ping also while sending: the answer shows the broker is there, otherwise the
						//read side times out when nothing comes back (e.g. the partner isn't on this broker)
						long now = System.currentTimeMillis();
						if (msg == null || now - lastPing > KEEPALIVE_SECONDS * 500L){
							out.write(ping);
							lastPing = now;
						}
						if (msg != null) out.write(msg);
						//several small packets are sent at once if they are waiting
						while ((msg = outbox.poll()) != null) out.write(msg);
						out.flush();
					}
				} catch (IOException | InterruptedException e){
					//closed, the connect loop starts over
				}
				try { s.close(); } catch (IOException e) { /* ignored */ }
			}
		};
		t.setName("Coop Relay Writer " + host);
		t.setDaemon(true);
		t.start();
		return t;
	}

	private void readLoop( InputStream in ) throws IOException {
		while (running){
			int[] header = readHeader(in);
			byte[] body = readFully(in, header[1]);
			if ((header[0] & 0xF0) == 0x30 && body.length >= 2){
				int topicLength = ((body[0] & 0xFF) << 8) | (body[1] & 0xFF);
				int off = 2 + topicLength;
				//QoS 1 or 2 would have a packet id, the relay only uses QoS 0
				if ((header[0] & 0x06) != 0) off += 2;
				if (off > body.length) continue;
				byte[] data = new byte[body.length - off];
				System.arraycopy(body, off, data, 0, data.length);
				sink.received(this, data);
			}
			//CONNACK, SUBACK and PINGRESP need no answer
		}
	}

	//***************************
	//*  MQTT 3.1.1 packets     *
	//***************************

	private static int[] readHeader( InputStream in ) throws IOException {
		int type = in.read();
		if (type < 0) throw new IOException("connection closed");
		int length = 0, shift = 0, b;
		do {
			b = in.read();
			if (b < 0) throw new IOException("connection closed");
			length |= (b & 0x7F) << shift;
			shift += 7;
		} while ((b & 0x80) != 0 && shift < 28);
		if (length > MAX_PACKET) throw new IOException("packet too large");
		return new int[]{type, length};
	}

	private static byte[] readFully( InputStream in, int n ) throws IOException {
		byte[] b = new byte[n];
		int off = 0;
		while (off < n){
			int r = in.read(b, off, n - off);
			if (r < 0) throw new IOException("connection closed");
			off += r;
		}
		return b;
	}

	private static void writeString( ByteArrayOutputStream out, String s ){
		byte[] b = s.getBytes(StandardCharsets.UTF_8);
		out.write(b.length >> 8);
		out.write(b.length);
		out.write(b, 0, b.length);
	}

	private static byte[] packet( int type, byte[] body ){
		ByteArrayOutputStream out = new ByteArrayOutputStream(body.length + 5);
		out.write(type);
		int n = body.length;
		do {
			int digit = n % 128;
			n /= 128;
			out.write(n > 0 ? digit | 0x80 : digit);
		} while (n > 0);
		out.write(body, 0, body.length);
		return out.toByteArray();
	}

	private static byte[] connect(){
		ByteArrayOutputStream body = new ByteArrayOutputStream();
		writeString(body, "MQTT");
		body.write(4);                      //protocol level 3.1.1
		body.write(0x02);                   //clean session, no user name or password
		body.write(KEEPALIVE_SECONDS >> 8);
		body.write(KEEPALIVE_SECONDS);
		StringBuilder id = new StringBuilder("spdkoop-");
		for (byte b : NetCrypto.randomBytes(8)) id.append(Integer.toHexString((b & 0xFF) | 0x100).substring(1));
		writeString(body, id.toString());
		return packet(0x10, body.toByteArray());
	}

	private static byte[] subscribe( String topic ){
		ByteArrayOutputStream body = new ByteArrayOutputStream();
		body.write(0);
		body.write(1);                      //packet id
		writeString(body, topic);
		body.write(0);                      //QoS 0
		return packet(0x82, body.toByteArray());
	}

	private static byte[] publish( String topic, byte[] data ){
		ByteArrayOutputStream body = new ByteArrayOutputStream(data.length + topic.length() + 2);
		writeString(body, topic);
		body.write(data, 0, data.length);
		return packet(0x30, body.toByteArray());
	}
}
