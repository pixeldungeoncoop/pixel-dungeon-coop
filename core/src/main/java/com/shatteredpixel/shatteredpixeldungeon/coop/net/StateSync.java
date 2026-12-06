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

import com.watabou.utils.Bundle;
import com.watabou.utils.StateTree;

import java.io.IOException;
import java.util.Arrays;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Game states from the host to the client (docs/networking.md, 2).
 *
 * The host sends the difference to the previous state, together with the checksum of the new state.
 * The client keeps a copy of the state tree, applies the difference and compares the checksum.
 * If anything doesn't match, it asks for a keyframe (the whole state, compressed).
 */
public class StateSync {

	private static final int KEYFRAME = 1;
	private static final int DELTA    = 2;

	//a state as the client shows it
	public static class Update {
		public final StateTree.Obj tree;
		public final Bundle meta;
		public final int seq;
		public final boolean keyframe;

		Update( StateTree.Obj tree, Bundle meta, int seq, boolean keyframe ){
			this.tree = tree;
			this.meta = meta;
			this.seq = seq;
			this.keyframe = keyframe;
		}

		//this update combined with an older one which was never shown
		Update after( Update older ){
			return new Update(tree, meta, seq, keyframe || older.keyframe);
		}
	}

	//***********
	//*  Host   *
	//***********

	//also read outside of the send lock, only to skip unchanged states early
	private static volatile StateTree.Node lastTree;
	private static volatile StateTree.Node lastMeta;
	private static int lastSeq = 0;
	private static volatile boolean keyframeNeeded = true;

	//statistics for the debug display
	public static volatile int lastBytes;
	public static volatile int keyframes;
	public static volatile int resyncs;

	public static void onNewSession(){
		synchronized (NetSession.sendLock){
			keyframeNeeded = true;
			lastTree = null;
			lastMeta = null;
			mirror = null;
			mirrorSeq = -1;
			resyncRequested = 0;
		}
	}

	public static void requestKeyframe(){
		keyframeNeeded = true;
	}

	public static int lastSentSeq(){
		return lastSeq;
	}

	/**
	 * Sends a state, if it differs from the last one. Must be called at a point where the game state
	 * is consistent (docs/networking.md, 2.1).
	 * levelChanged: the level was replaced, a keyframe is smaller than the difference.
	 */
	public static void send( final StateTree.Obj tree, final Bundle meta, final boolean levelChanged ){
		final StateTree.Node metaTree = meta.toTree();
		//the expensive parts don't need the order of the reliable channel, they run before taking its lock
		if (!keyframeNeeded && !levelChanged && tree.equals(lastTree) && metaTree.equals(lastMeta)) return;
		final byte[] canonical = StateTree.canonical(tree);
		final int crc = StateTree.checksum(canonical);
		final byte[] packedKeyframe = keyframeNeeded || lastTree == null || levelChanged ? deflate(canonical) : null;

		NetSession.sendState(new NetSession.StateEncoder() {
			@Override
			public boolean write( StateTree.Writer w ) {
				boolean keyframe = keyframeNeeded || lastTree == null || levelChanged;
				if (!keyframe && tree.equals(lastTree) && metaTree.equals(lastMeta)) return false;

				int seq = ++lastSeq;
				int start = w.length();
				w.writeVarint(seq);
				w.writeInt32(crc);
				StateTree.write(w, metaTree);
				if (keyframe){
					w.writeByte(KEYFRAME);
					//a keyframe can become necessary in the meantime (new session, resync)
					byte[] packed = packedKeyframe != null ? packedKeyframe : deflate(canonical);
					w.writeVarint(canonical.length);
					w.writeVarint(packed.length);
					w.writeBytes(packed, 0, packed.length);
					keyframes++;
				} else {
					w.writeByte(DELTA);
					w.writeVarint(seq - 1);
					StateTree.writeDiff(w, lastTree, tree);
				}
				lastBytes = w.length() - start;
				Net.debug((keyframe ? "keyframe " : "delta ") + seq + ": " + lastBytes + " bytes (full state " + canonical.length + ")");
				lastTree = tree;
				lastMeta = metaTree;
				keyframeNeeded = false;
				return true;
			}
		});
	}

	private static byte[] deflate( byte[] data ){
		Deflater d = new Deflater(Deflater.BEST_COMPRESSION);
		d.setInput(data);
		d.finish();
		byte[] buf = new byte[Math.max(64, data.length / 2)];
		int n = 0;
		while (!d.finished()){
			if (n == buf.length) buf = Arrays.copyOf(buf, buf.length * 2);
			n += d.deflate(buf, n, buf.length - n);
		}
		d.end();
		return Arrays.copyOf(buf, n);
	}

	private static byte[] inflate( byte[] data, int size ) throws IOException {
		if (size < 0 || size > 64 * 1024 * 1024) throw new IOException("bad keyframe size");
		Inflater inf = new Inflater();
		inf.setInput(data);
		byte[] out = new byte[size];
		try {
			int n = 0;
			while (n < size && !inf.finished()){
				int r = inf.inflate(out, n, size - n);
				if (r == 0 && (inf.needsInput() || inf.needsDictionary())) break;
				n += r;
			}
			if (n != size) throw new IOException("short keyframe");
		} catch (DataFormatException e){
			throw new IOException(e);
		} finally {
			inf.end();
		}
		return out;
	}

	//*************
	//*  Client   *
	//*************

	//only used on the network thread
	private static StateTree.Obj mirror;
	private static int mirrorSeq = -1;
	private static long resyncRequested = 0;

	//decodes a state message, null if it can't be used (a keyframe has been requested then)
	static Update receive( StateTree.Reader r ) throws IOException {
		int seq = (int) r.readVarint();
		int crc = r.readInt32();
		Bundle meta = Bundle.fromTree(StateTree.read(r));
		int kind = r.readByte();

		StateTree.Node tree;
		if (kind == KEYFRAME){
			//not readCount: a state compresses to less than an eighth (the vault, log of 14.11.2026), its size is
			//checked by inflate
			long size = r.readVarint();
			byte[] canonical = inflate(r.readBytes(r.readCount()), size > Integer.MAX_VALUE ? -1 : (int) size);
			tree = StateTree.read(new StateTree.Reader(canonical, null));
		} else if (kind == DELTA){
			int base = (int) r.readVarint();
			if (mirror == null || base != mirrorSeq){
				//an earlier state was broken, this one can't be applied. It is still read to the end,
				//so that the string table stays in step with the host.
				StateTree.skipDiff(r);
				requestResync("missing base " + base + ", have " + mirrorSeq);
				return null;
			}
			tree = StateTree.applyDiff(r, mirror);
		} else {
			throw new IOException("unknown state kind " + kind);
		}

		if (!(tree instanceof StateTree.Obj) || StateTree.checksum(tree) != crc){
			mirror = null;
			mirrorSeq = -1;
			requestResync("checksum mismatch in state " + seq);
			return null;
		}
		mirror = (StateTree.Obj) tree;
		mirrorSeq = seq;
		resyncRequested = 0;
		return new Update(mirror, meta, seq, kind == KEYFRAME);
	}

	private static void requestResync( String why ){
		long now = System.currentTimeMillis();
		if (now - resyncRequested < 2000) return;
		resyncRequested = now;
		resyncs++;
		Net.debug("requesting keyframe: " + why);
		NetSession.send(NetSession.message("resync"));
	}
}
