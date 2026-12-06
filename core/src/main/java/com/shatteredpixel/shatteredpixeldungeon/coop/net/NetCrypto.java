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

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Cryptography of the online connection (docs/networking.md, 4.3).
 * Only algorithms which exist on Android 5 and every desktop JVM: ECDH P-256, HMAC-SHA256, AES-GCM.
 */
public class NetCrypto {

	public static final int TAG_LENGTH = 16;

	private static final SecureRandom random = new SecureRandom();

	public static byte[] randomBytes( int n ){
		byte[] b = new byte[n];
		random.nextBytes(b);
		return b;
	}

	public static int randomInt(){
		return random.nextInt();
	}

	public static KeyPair newKeyPair() throws GeneralSecurityException {
		KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
		gen.initialize(new ECGenParameterSpec("secp256r1"), random);
		return gen.generateKeyPair();
	}

	public static byte[] encodePublic( KeyPair pair ){
		return pair.getPublic().getEncoded();
	}

	public static byte[] sharedSecret( KeyPair own, byte[] peerPublic ) throws GeneralSecurityException {
		PublicKey peer = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(peerPublic));
		KeyAgreement ka = KeyAgreement.getInstance("ECDH");
		ka.init(own.getPrivate());
		ka.doPhase(peer, true);
		return ka.generateSecret();
	}

	public static byte[] hmac( byte[] key, byte[]... parts ){
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(key, "HmacSHA256"));
			for (byte[] p : parts) mac.update(p);
			return mac.doFinal();
		} catch (GeneralSecurityException e){
			throw new IllegalStateException(e);
		}
	}

	public static byte[] sha256( byte[]... parts ){
		try {
			MessageDigest md = MessageDigest.getInstance("SHA-256");
			for (byte[] p : parts) md.update(p);
			return md.digest();
		} catch (GeneralSecurityException e){
			throw new IllegalStateException(e);
		}
	}

	//compares without leaking where the first difference is
	public static boolean equal( byte[] a, byte[] b ){
		return MessageDigest.isEqual(a, b);
	}

	/**
	 * The keys of one session. Both come from the ECDH secret and the secret of the invite:
	 * only who has the invite can derive them, and a recorded session can't be decrypted later.
	 */
	public static class Keys {
		public final byte[] clientToHost;
		public final byte[] hostToClient;

		Keys( byte[] c2h, byte[] h2c ){
			clientToHost = c2h;
			hostToClient = h2c;
		}
	}

	public static Keys deriveKeys( byte[] inviteSecret, byte[] ecdhSecret, byte[] transcript ){
		byte[] prk = hmac(inviteSecret, ecdhSecret, sha256(transcript));
		byte[] c2h = Arrays.copyOf(hmac(prk, "spdkoop c2h".getBytes(), new byte[]{1}), 16);
		byte[] h2c = Arrays.copyOf(hmac(prk, "spdkoop h2c".getBytes(), new byte[]{1}), 16);
		return new Keys(c2h, h2c);
	}

	private static byte[] nonce( int direction, long seq ){
		byte[] n = new byte[12];
		n[0] = (byte) direction;
		for (int i = 0; i < 8; i++) n[4 + i] = (byte)(seq >>> (56 - 8*i));
		return n;
	}

	//encrypts plain into out at outOff, the header (aad) is authenticated too. Returns the written length.
	public static int seal( byte[] key, int direction, long seq, byte[] aad, int aadLen,
	                        byte[] plain, int plainLen, byte[] out, int outOff ){
		try {
			Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
			c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_LENGTH * 8, nonce(direction, seq)));
			c.updateAAD(aad, 0, aadLen);
			return c.doFinal(plain, 0, plainLen, out, outOff);
		} catch (GeneralSecurityException e){
			throw new IllegalStateException(e);
		}
	}

	/**
	 * Encrypts a whole packet with a random nonce, which is put in front. Used for everything that
	 * goes over a relay, including the handshake: only holders of the invite can read or inject there.
	 */
	public static byte[] sealEnvelope( byte[] key, byte[] data, int len ){
		byte[] nonce = randomBytes(12);
		try {
			Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
			c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_LENGTH * 8, nonce));
			byte[] out = new byte[12 + len + TAG_LENGTH];
			System.arraycopy(nonce, 0, out, 0, 12);
			c.doFinal(data, 0, len, out, 12);
			return out;
		} catch (GeneralSecurityException e){
			throw new IllegalStateException(e);
		}
	}

	//the packet inside an envelope, or null if it wasn't sealed with this key
	public static byte[] openEnvelope( byte[] key, byte[] envelope ){
		if (envelope.length < 12 + TAG_LENGTH) return null;
		try {
			Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
			c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
					new GCMParameterSpec(TAG_LENGTH * 8, Arrays.copyOf(envelope, 12)));
			return c.doFinal(envelope, 12, envelope.length - 12);
		} catch (GeneralSecurityException e){
			return null;
		}
	}

	//returns the decrypted data, or null if the packet wasn't encrypted with this key or was changed
	public static byte[] open( byte[] key, int direction, long seq, byte[] aad, int aadLen,
	                           byte[] data, int off, int len ){
		if (len < TAG_LENGTH) return null;
		try {
			Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
			c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_LENGTH * 8, nonce(direction, seq)));
			c.updateAAD(aad, 0, aadLen);
			return c.doFinal(data, off, len);
		} catch (GeneralSecurityException e){
			return null;
		}
	}
}
