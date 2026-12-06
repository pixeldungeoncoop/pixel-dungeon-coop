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

package com.watabou.utils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.TreeMap;
import java.util.zip.CRC32;

/**
 * Immutable, compact tree form of a bundle, used by online coop to send game states (docs/networking.md, 2.2/2.3).
 *
 * - A canonical binary encoding (sorted keys, typed values), so both devices compute the same checksum.
 * - A diff between two trees, which only contains what changed, and the matching patch.
 * Patching shares all unchanged subtrees with the old tree, so changed parts can be found by reference.
 */
public final class StateTree {

	private StateTree(){}

	public static final int NULL   = 0;
	public static final int FALSE  = 1;
	public static final int TRUE   = 2;
	public static final int INT    = 3;
	public static final int LONG   = 4;
	public static final int FLOAT  = 5;
	public static final int DOUBLE = 6;
	public static final int STRING = 7;
	public static final int OBJECT = 8;
	public static final int ARRAY  = 9;
	public static final int INTS   = 10;
	public static final int BOOLS  = 11;

	//************
	//*  Nodes   *
	//************

	public static abstract class Node {

		private int hash;
		private boolean hashed;

		public abstract int kind();

		protected abstract int computeHash();

		protected abstract boolean sameAs( Node other );

		@Override
		public final int hashCode() {
			if (!hashed){
				hash = computeHash();
				hashed = true;
			}
			return hash;
		}

		@Override
		public final boolean equals( Object o ) {
			if (o == this) return true;
			if (!(o instanceof Node)) return false;
			Node n = (Node)o;
			return n.kind() == kind() && n.hashCode() == hashCode() && sameAs(n);
		}

		public boolean isContainer(){
			int k = kind();
			return k == OBJECT || k == ARRAY || k == INTS || k == BOOLS;
		}
	}

	//null, booleans, numbers and strings
	public static final class Value extends Node {

		private final int kind;
		private final long bits;
		private final String str;

		private Value( int kind, long bits, String str ){
			this.kind = kind;
			this.bits = bits;
			this.str = str;
		}

		public static final Value NULL_VALUE  = new Value(NULL, 0, null);
		public static final Value FALSE_VALUE = new Value(FALSE, 0, null);
		public static final Value TRUE_VALUE  = new Value(TRUE, 0, null);

		public static Value ofInt( int v )       { return new Value(INT, v, null); }
		public static Value ofLong( long v )     { return new Value(LONG, v, null); }
		public static Value ofFloat( float v )   { return new Value(FLOAT, Float.floatToRawIntBits(v), null); }
		public static Value ofDouble( double v ) { return new Value(DOUBLE, Double.doubleToRawLongBits(v), null); }
		public static Value ofBool( boolean v )  { return v ? TRUE_VALUE : FALSE_VALUE; }
		public static Value ofString( String s ) { return s == null ? NULL_VALUE : new Value(STRING, 0, s); }

		@Override
		public int kind() {
			return kind;
		}

		public long asLong(){
			switch (kind){
				case INT: case LONG: return bits;
				case FLOAT: return (long)Float.intBitsToFloat((int)bits);
				case DOUBLE: return (long)Double.longBitsToDouble(bits);
				case TRUE: return 1;
				default: return 0;
			}
		}

		public double asDouble(){
			switch (kind){
				case FLOAT: return Float.intBitsToFloat((int)bits);
				case DOUBLE: return Double.longBitsToDouble(bits);
				default: return asLong();
			}
		}

		public String asString(){
			return str;
		}

		@Override
		protected int computeHash() {
			return 31 * (31 * kind + (int)(bits ^ (bits >>> 32))) + (str == null ? 0 : str.hashCode());
		}

		@Override
		protected boolean sameAs( Node other ) {
			Value v = (Value)other;
			return v.bits == bits && (str == null ? v.str == null : str.equals(v.str));
		}
	}

	public static final class Obj extends Node {

		//sorted
		private final String[] keys;
		private final Node[] vals;

		private Obj( String[] keys, Node[] vals ){
			this.keys = keys;
			this.vals = vals;
		}

		public static Obj of( TreeMap<String, Node> map ){
			String[] k = new String[map.size()];
			Node[] v = new Node[map.size()];
			int i = 0;
			for (String key : map.keySet()){
				k[i] = key;
				v[i] = map.get(key);
				i++;
			}
			return new Obj(k, v);
		}

		@Override
		public int kind() {
			return OBJECT;
		}

		public int size(){
			return keys.length;
		}

		public String key( int i ){
			return keys[i];
		}

		public Node value( int i ){
			return vals[i];
		}

		public Node get( String key ){
			int i = Arrays.binarySearch(keys, key);
			return i >= 0 ? vals[i] : null;
		}

		public TreeMap<String, Node> toMap(){
			TreeMap<String, Node> map = new TreeMap<>();
			for (int i = 0; i < keys.length; i++) map.put(keys[i], vals[i]);
			return map;
		}

		@Override
		protected int computeHash() {
			int h = OBJECT;
			for (int i = 0; i < keys.length; i++){
				h = 31 * h + keys[i].hashCode();
				h = 31 * h + vals[i].hashCode();
			}
			return h;
		}

		@Override
		protected boolean sameAs( Node other ) {
			Obj o = (Obj)other;
			return Arrays.equals(keys, o.keys) && Arrays.equals(vals, o.vals);
		}
	}

	public static final class Arr extends Node {

		private final Node[] items;

		public Arr( Node[] items ){
			this.items = items;
		}

		@Override
		public int kind() {
			return ARRAY;
		}

		public int size(){
			return items.length;
		}

		public Node get( int i ){
			return items[i];
		}

		@Override
		protected int computeHash() {
			return 31 * ARRAY + Arrays.hashCode(items);
		}

		@Override
		protected boolean sameAs( Node other ) {
			return Arrays.equals(items, ((Arr)other).items);
		}
	}

	public static final class Ints extends Node {

		private final int[] values;

		public Ints( int[] values ){
			this.values = values;
		}

		@Override
		public int kind() {
			return INTS;
		}

		public int size(){
			return values.length;
		}

		public int get( int i ){
			return values[i];
		}

		@Override
		protected int computeHash() {
			return 31 * INTS + Arrays.hashCode(values);
		}

		@Override
		protected boolean sameAs( Node other ) {
			return Arrays.equals(values, ((Ints)other).values);
		}
	}

	public static final class Bools extends Node {

		private final boolean[] values;

		public Bools( boolean[] values ){
			this.values = values;
		}

		@Override
		public int kind() {
			return BOOLS;
		}

		public int size(){
			return values.length;
		}

		public boolean get( int i ){
			return values[i];
		}

		@Override
		protected int computeHash() {
			return 31 * BOOLS + Arrays.hashCode(values);
		}

		@Override
		protected boolean sameAs( Node other ) {
			return Arrays.equals(values, ((Bools)other).values);
		}
	}

	//******************
	//*  JSON bridge   *
	//******************

	//only methods which also exist in the Android version of org.json are used here
	static Node fromJson( Object v ){
		if (v == null || v == JSONObject.NULL) return Value.NULL_VALUE;
		if (v instanceof Boolean) return Value.ofBool((Boolean) v);
		if (v instanceof Integer || v instanceof Short || v instanceof Byte) return Value.ofInt(((Number) v).intValue());
		if (v instanceof Long) return Value.ofLong((Long) v);
		if (v instanceof Float) return Value.ofFloat((Float) v);
		if (v instanceof Double) return Value.ofDouble((Double) v);
		if (v instanceof Number){
			Number n = (Number) v;
			if (n.doubleValue() == n.longValue()) return Value.ofLong(n.longValue());
			return Value.ofDouble(n.doubleValue());
		}
		if (v instanceof String) return Value.ofString((String) v);
		if (v instanceof JSONObject){
			JSONObject o = (JSONObject) v;
			TreeMap<String, Node> map = new TreeMap<>();
			Iterator<String> it = o.keys();
			while (it.hasNext()){
				String key = it.next();
				map.put(key, fromJson(o.opt(key)));
			}
			return Obj.of(map);
		}
		if (v instanceof JSONArray){
			JSONArray a = (JSONArray) v;
			int n = a.length();
			boolean allInts = n > 0, allBools = n > 0;
			for (int i = 0; i < n; i++){
				Object e = a.opt(i);
				if (!(e instanceof Integer)) allInts = false;
				if (!(e instanceof Boolean)) allBools = false;
			}
			if (allInts){
				int[] vals = new int[n];
				for (int i = 0; i < n; i++) vals[i] = (Integer) a.opt(i);
				return new Ints(vals);
			} else if (allBools){
				boolean[] vals = new boolean[n];
				for (int i = 0; i < n; i++) vals[i] = (Boolean) a.opt(i);
				return new Bools(vals);
			}
			Node[] items = new Node[n];
			for (int i = 0; i < n; i++) items[i] = fromJson(a.opt(i));
			return new Arr(items);
		}
		return Value.ofString(String.valueOf(v));
	}

	static Object toJson( Node n ){
		try {
			switch (n.kind()){
				case NULL: default:
					return JSONObject.NULL;
				case FALSE:
					return Boolean.FALSE;
				case TRUE:
					return Boolean.TRUE;
				case INT:
					return (int)((Value) n).bits;
				case LONG:
					return ((Value) n).bits;
				case FLOAT: case DOUBLE:
					return ((Value) n).asDouble();
				case STRING:
					return ((Value) n).str;
				case OBJECT:
					Obj o = (Obj) n;
					JSONObject jo = new JSONObject();
					for (int i = 0; i < o.keys.length; i++){
						jo.put(o.keys[i], toJson(o.vals[i]));
					}
					return jo;
				case ARRAY:
					JSONArray ja = new JSONArray();
					for (Node item : ((Arr) n).items) ja.put(toJson(item));
					return ja;
				case INTS:
					JSONArray ji = new JSONArray();
					for (int i : ((Ints) n).values) ji.put(i);
					return ji;
				case BOOLS:
					JSONArray jb = new JSONArray();
					for (boolean b : ((Bools) n).values) jb.put(b);
					return jb;
			}
		} catch (JSONException e){
			throw new IllegalStateException(e);
		}
	}

	//****************************
	//*  Binary reading/writing  *
	//****************************

	/**
	 * Strings already sent once are referred to by number. Writer and reader must see the same
	 * sequence of strings, which the reliable, ordered channel guarantees.
	 */
	public static final class StringTable {

		private static final int MAX = 8192;

		private final HashMap<String, Integer> ids = new HashMap<>();
		private final ArrayList<String> list = new ArrayList<>();

		public void reset(){
			ids.clear();
			list.clear();
		}
	}

	public static final class Writer {

		private byte[] buf;
		private int len;
		private final StringTable table;

		public Writer( StringTable table ){
			this(256, table);
		}

		public Writer( int capacity, StringTable table ){
			buf = new byte[Math.max(16, capacity)];
			this.table = table;
		}

		private void ensure( int extra ){
			if (len + extra > buf.length){
				buf = Arrays.copyOf(buf, Math.max(buf.length * 2, len + extra));
			}
		}

		public int length(){
			return len;
		}

		public byte[] toByteArray(){
			return Arrays.copyOf(buf, len);
		}

		public byte[] buffer(){
			return buf;
		}

		public void writeByte( int b ){
			ensure(1);
			buf[len++] = (byte)b;
		}

		public void writeBytes( byte[] b, int off, int n ){
			ensure(n);
			System.arraycopy(b, off, buf, len, n);
			len += n;
		}

		public void writeInt32( int v ){
			ensure(4);
			buf[len++] = (byte)(v >>> 24);
			buf[len++] = (byte)(v >>> 16);
			buf[len++] = (byte)(v >>> 8);
			buf[len++] = (byte)v;
		}

		public void writeInt64( long v ){
			writeInt32((int)(v >>> 32));
			writeInt32((int)v);
		}

		public void writeVarint( long v ){
			ensure(10);
			while ((v & ~0x7FL) != 0){
				buf[len++] = (byte)((v & 0x7F) | 0x80);
				v >>>= 7;
			}
			buf[len++] = (byte)v;
		}

		public void writeSigned( long v ){
			writeVarint((v << 1) ^ (v >> 63));
		}

		public void writeString( String s ){
			if (table != null){
				Integer id = table.ids.get(s);
				if (id != null){
					writeVarint(id + 1);
					return;
				}
				writeVarint(0);
				if (table.list.size() < StringTable.MAX){
					table.ids.put(s, table.list.size());
					table.list.add(s);
				}
			}
			byte[] b = s.getBytes(StandardCharsets.UTF_8);
			writeVarint(b.length);
			writeBytes(b, 0, b.length);
		}
	}

	public static final class Reader {

		private final byte[] buf;
		private int pos;
		private final int end;
		private final StringTable table;

		public Reader( byte[] buf, StringTable table ){
			this(buf, 0, buf.length, table);
		}

		public Reader( byte[] buf, int off, int len, StringTable table ){
			this.buf = buf;
			this.pos = off;
			this.end = off + len;
			this.table = table;
		}

		public boolean hasMore(){
			return pos < end;
		}

		public int position(){
			return pos;
		}

		public int remaining(){
			return end - pos;
		}

		public int readByte() throws IOException {
			if (pos >= end) throw new IOException("end of data");
			return buf[pos++] & 0xFF;
		}

		public byte[] readBytes( int n ) throws IOException {
			if (n < 0 || pos + n > end) throw new IOException("end of data");
			byte[] b = Arrays.copyOfRange(buf, pos, pos + n);
			pos += n;
			return b;
		}

		public int readInt32() throws IOException {
			return (readByte() << 24) | (readByte() << 16) | (readByte() << 8) | readByte();
		}

		public long readInt64() throws IOException {
			return ((long)readInt32() << 32) | (readInt32() & 0xFFFFFFFFL);
		}

		public long readVarint() throws IOException {
			long result = 0;
			for (int shift = 0; shift < 64; shift += 7){
				int b = readByte();
				result |= (long)(b & 0x7F) << shift;
				if ((b & 0x80) == 0) return result;
			}
			throw new IOException("bad varint");
		}

		public int readCount() throws IOException {
			long v = readVarint();
			//no list can be longer than the remaining data (bools use one bit per entry)
			if (v < 0 || v > ((end - pos + 1L) << 3)) throw new IOException("bad length " + v);
			return (int)v;
		}

		//an index or count in a patch, which may be much larger than the remaining data
		public int readIndex() throws IOException {
			long v = readVarint();
			if (v < 0 || v > (1 << 24)) throw new IOException("bad index " + v);
			return (int)v;
		}

		public long readSigned() throws IOException {
			long v = readVarint();
			return (v >>> 1) ^ -(v & 1);
		}

		public String readString() throws IOException {
			if (table != null){
				long id = readVarint();
				if (id > 0){
					if (id > table.list.size()) throw new IOException("unknown string " + id);
					return table.list.get((int)id - 1);
				}
			}
			int n = readCount();
			String s = new String(readBytes(n), StandardCharsets.UTF_8);
			if (table != null && table.list.size() < StringTable.MAX){
				table.ids.put(s, table.list.size());
				table.list.add(s);
			}
			return s;
		}
	}

	public static void write( Writer w, Node n ){
		int kind = n.kind();
		w.writeByte(kind);
		switch (kind){
			case NULL: case FALSE: case TRUE:
				break;
			case INT: case LONG:
				w.writeSigned(((Value) n).bits);
				break;
			case FLOAT:
				w.writeInt32((int)((Value) n).bits);
				break;
			case DOUBLE:
				w.writeInt64(((Value) n).bits);
				break;
			case STRING:
				w.writeString(((Value) n).str);
				break;
			case OBJECT:
				Obj o = (Obj) n;
				w.writeVarint(o.keys.length);
				for (int i = 0; i < o.keys.length; i++){
					w.writeString(o.keys[i]);
					write(w, o.vals[i]);
				}
				break;
			case ARRAY:
				Arr a = (Arr) n;
				w.writeVarint(a.items.length);
				for (Node item : a.items) write(w, item);
				break;
			case INTS:
				int[] iv = ((Ints) n).values;
				w.writeVarint(iv.length);
				for (int v : iv) w.writeSigned(v);
				break;
			case BOOLS:
				boolean[] bv = ((Bools) n).values;
				w.writeVarint(bv.length);
				writeBits(w, bv);
				break;
		}
	}

	private static void writeBits( Writer w, boolean[] bv ){
		int cur = 0;
		for (int i = 0; i < bv.length; i++){
			if (bv[i]) cur |= 1 << (i & 7);
			if ((i & 7) == 7){
				w.writeByte(cur);
				cur = 0;
			}
		}
		if ((bv.length & 7) != 0) w.writeByte(cur);
	}

	private static boolean[] readBits( Reader r, int n ) throws IOException {
		boolean[] bv = new boolean[n];
		int cur = 0;
		for (int i = 0; i < n; i++){
			if ((i & 7) == 0) cur = r.readByte();
			bv[i] = (cur & (1 << (i & 7))) != 0;
		}
		return bv;
	}

	public static Node read( Reader r ) throws IOException {
		int kind = r.readByte();
		switch (kind){
			case NULL:  return Value.NULL_VALUE;
			case FALSE: return Value.FALSE_VALUE;
			case TRUE:  return Value.TRUE_VALUE;
			case INT:   return Value.ofInt((int) r.readSigned());
			case LONG:  return Value.ofLong(r.readSigned());
			case FLOAT: return new Value(FLOAT, r.readInt32(), null);
			case DOUBLE: return new Value(DOUBLE, r.readInt64(), null);
			case STRING: return Value.ofString(r.readString());
			case OBJECT: {
				int n = r.readCount();
				String[] keys = new String[n];
				Node[] vals = new Node[n];
				for (int i = 0; i < n; i++){
					keys[i] = r.readString();
					vals[i] = read(r);
					if (i > 0 && keys[i-1].compareTo(keys[i]) >= 0) throw new IOException("unsorted keys");
				}
				return new Obj(keys, vals);
			}
			case ARRAY: {
				int n = r.readCount();
				Node[] items = new Node[n];
				for (int i = 0; i < n; i++) items[i] = read(r);
				return new Arr(items);
			}
			case INTS: {
				int n = r.readCount();
				int[] vals = new int[n];
				for (int i = 0; i < n; i++) vals[i] = (int) r.readSigned();
				return new Ints(vals);
			}
			case BOOLS: {
				int n = r.readCount();
				return new Bools(readBits(r, n));
			}
			default:
				throw new IOException("unknown node kind " + kind);
		}
	}

	//the canonical encoding of a tree, without string table. Used for keyframes and checksums.
	public static byte[] canonical( Node n ){
		Writer w = new Writer(64 * 1024, null);
		write(w, n);
		return w.toByteArray();
	}

	public static int checksum( byte[] canonical ){
		CRC32 crc = new CRC32();
		crc.update(canonical, 0, canonical.length);
		return (int) crc.getValue();
	}

	public static int checksum( Node n ){
		Writer w = new Writer(64 * 1024, null);
		write(w, n);
		CRC32 crc = new CRC32();
		crc.update(w.buffer(), 0, w.length());
		return (int) crc.getValue();
	}

	//************
	//*  Diffs   *
	//************

	private static final int P_SET   = 0;
	private static final int P_OBJ   = 1;
	private static final int P_ARR   = 2;
	private static final int P_INTS  = 3;
	private static final int P_BOOLS = 4;
	private static final int P_DEL   = 5;

	private static final int OP_COPY  = 0;
	private static final int OP_PATCH = 1;
	private static final int OP_NEW   = 2;

	/**
	 * Writes the changes from a to b. Writing a diff for equal trees is allowed, it is just a full copy of b.
	 */
	public static void writeDiff( Writer w, Node a, Node b ){
		if (a != null && a.kind() == b.kind()){
			switch (b.kind()){
				case OBJECT:
					w.writeByte(P_OBJ);
					writeObjDiff(w, (Obj) a, (Obj) b);
					return;
				case ARRAY:
					if (writeArrDiff(w, (Arr) a, (Arr) b)) return;
					break;
				case INTS:
					if (writeIntsDiff(w, (Ints) a, (Ints) b)) return;
					break;
				case BOOLS:
					if (writeBoolsDiff(w, (Bools) a, (Bools) b)) return;
					break;
			}
		}
		w.writeByte(P_SET);
		write(w, b);
	}

	private static void writeObjDiff( Writer w, Obj a, Obj b ){
		ArrayList<String> changed = new ArrayList<>();
		int i = 0, j = 0;
		while (i < a.keys.length || j < b.keys.length){
			int c;
			if (i >= a.keys.length) c = 1;
			else if (j >= b.keys.length) c = -1;
			else c = a.keys[i].compareTo(b.keys[j]);
			if (c < 0){
				changed.add(a.keys[i]);
				i++;
			} else if (c > 0){
				changed.add(b.keys[j]);
				j++;
			} else {
				if (!a.vals[i].equals(b.vals[j])) changed.add(b.keys[j]);
				i++;
				j++;
			}
		}
		w.writeVarint(changed.size());
		for (String key : changed){
			w.writeString(key);
			Node nb = b.get(key);
			if (nb == null){
				w.writeByte(P_DEL);
			} else {
				writeDiff(w, a.get(key), nb);
			}
		}
	}

	//identity of array elements, so that reordered or removed elements don't change everything after them
	private static String[] identities( Arr a ){
		String[] ids = new String[a.items.length];
		HashMap<String, Boolean> seen = new HashMap<>();
		for (int i = 0; i < ids.length; i++){
			if (!(a.items[i] instanceof Obj)) return null;
			Obj o = (Obj) a.items[i];
			String id = null;
			Node n;
			if ((n = o.get("id")) instanceof Value && (n.kind() == INT || n.kind() == LONG)){
				id = "a" + ((Value) n).bits;
			} else if ((n = o.get("item_id")) instanceof Value && n.kind() == INT){
				id = "i" + ((Value) n).bits;
			} else if ((n = o.get("pos")) instanceof Value && n.kind() == INT){
				Node cls = o.get("__className");
				id = "p" + ((Value) n).bits + (cls instanceof Value ? ((Value) cls).str : "");
			} else if ((n = o.get("__className")) instanceof Value && n.kind() == STRING){
				id = "c" + ((Value) n).str;
			}
			if (id == null || seen.put(id, Boolean.TRUE) != null) return null;
			ids[i] = id;
		}
		return ids;
	}

	private static boolean writeArrDiff( Writer w, Arr a, Arr b ){
		String[] ida = identities(a);
		String[] idb = ida == null ? null : identities(b);
		HashMap<String, Integer> oldIndex = null;
		if (ida != null && idb != null){
			oldIndex = new HashMap<>();
			for (int i = 0; i < ida.length; i++) oldIndex.put(ida[i], i);
		}

		//find the old element for each new one
		int[] from = new int[b.items.length];
		int reused = 0;
		for (int j = 0; j < from.length; j++){
			int o;
			if (oldIndex != null){
				Integer idx = oldIndex.get(idb[j]);
				o = idx == null ? -1 : idx;
			} else {
				o = j < a.items.length ? j : -1;
			}
			if (o >= 0 && !a.items[o].equals(b.items[j])
					&& !(a.items[o].isContainer() && a.items[o].kind() == b.items[j].kind())){
				o = -1;
			}
			from[j] = o;
			if (o >= 0) reused++;
		}
		//nothing in common, a full copy is shorter
		if (reused == 0 && b.items.length > 0) return false;

		w.writeByte(P_ARR);
		w.writeVarint(b.items.length);
		int j = 0;
		while (j < from.length){
			int o = from[j];
			if (o >= 0 && a.items[o].equals(b.items[j])){
				int count = 1;
				while (j + count < from.length && from[j + count] == o + count
						&& a.items[o + count].equals(b.items[j + count])){
					count++;
				}
				w.writeByte(OP_COPY);
				w.writeVarint(o);
				w.writeVarint(count);
				j += count;
			} else if (o >= 0){
				w.writeByte(OP_PATCH);
				w.writeVarint(o);
				writeDiff(w, a.items[o], b.items[j]);
				j++;
			} else {
				w.writeByte(OP_NEW);
				write(w, b.items[j]);
				j++;
			}
		}
		return true;
	}

	private static boolean writeIntsDiff( Writer w, Ints a, Ints b ){
		int n = b.values.length;
		if (a.values.length != n) return false;
		ArrayList<int[]> runs = diffRuns(n, i -> a.values[i] != b.values[i]);
		int changed = 0;
		for (int[] r : runs) changed += r[1];
		if (changed * 2 > n) return false;
		w.writeByte(P_INTS);
		w.writeVarint(runs.size());
		int last = 0;
		for (int[] r : runs){
			w.writeVarint(r[0] - last);
			w.writeVarint(r[1]);
			for (int i = r[0]; i < r[0] + r[1]; i++) w.writeSigned(b.values[i]);
			last = r[0] + r[1];
		}
		return true;
	}

	private static boolean writeBoolsDiff( Writer w, Bools a, Bools b ){
		int n = b.values.length;
		if (a.values.length != n) return false;
		//runs of changed values, which are flipped by the patch
		ArrayList<int[]> runs = diffRuns(n, i -> a.values[i] != b.values[i]);
		if (runs.size() * 3 > n / 8 + 1) return false;
		w.writeByte(P_BOOLS);
		w.writeVarint(runs.size());
		int last = 0;
		for (int[] r : runs){
			w.writeVarint(r[0] - last);
			w.writeVarint(r[1]);
			last = r[0] + r[1];
		}
		return true;
	}

	private interface IndexCheck {
		boolean differs( int i );
	}

	//runs of differing indices as {start, length}, for bool arrays only exact runs (they are flipped)
	private static ArrayList<int[]> diffRuns( int n, IndexCheck check ){
		ArrayList<int[]> runs = new ArrayList<>();
		int i = 0;
		while (i < n){
			if (!check.differs(i)){
				i++;
				continue;
			}
			int start = i;
			while (i < n && check.differs(i)) i++;
			runs.add(new int[]{start, i - start});
		}
		return runs;
	}

	//reads a diff without applying it, so that the string table stays in step
	public static void skipDiff( Reader r ) throws IOException {
		int p = r.readByte();
		switch (p){
			case P_SET:
				read(r);
				return;
			case P_OBJ: {
				int n = r.readCount();
				for (int i = 0; i < n; i++){
					r.readString();
					if (r.pos < r.end && (r.buf[r.pos] & 0xFF) == P_DEL){
						r.pos++;
					} else {
						skipDiff(r);
					}
				}
				return;
			}
			case P_ARR: {
				int n = r.readIndex();
				int j = 0;
				while (j < n){
					int op = r.readByte();
					if (op == OP_COPY){
						r.readIndex();
						j += r.readIndex();
					} else if (op == OP_PATCH){
						r.readIndex();
						skipDiff(r);
						j++;
					} else if (op == OP_NEW){
						read(r);
						j++;
					} else {
						throw new IOException("bad array op " + op);
					}
				}
				return;
			}
			case P_INTS: {
				int runs = r.readCount();
				for (int k = 0; k < runs; k++){
					r.readIndex();
					int len = r.readIndex();
					for (int i = 0; i < len; i++) r.readSigned();
				}
				return;
			}
			case P_BOOLS: {
				int runs = r.readCount();
				for (int k = 0; k < runs; k++){
					r.readIndex();
					r.readIndex();
				}
				return;
			}
			default:
				throw new IOException("unknown patch " + p);
		}
	}

	public static Node applyDiff( Reader r, Node a ) throws IOException {
		int p = r.readByte();
		switch (p){
			case P_SET:
				return read(r);
			case P_OBJ: {
				if (!(a instanceof Obj)) throw new IOException("object patch on " + (a == null ? "null" : a.kind()));
				TreeMap<String, Node> map = ((Obj) a).toMap();
				int n = r.readCount();
				for (int i = 0; i < n; i++){
					String key = r.readString();
					if (r.pos < r.end && (r.buf[r.pos] & 0xFF) == P_DEL){
						r.pos++;
						map.remove(key);
					} else {
						map.put(key, applyDiff(r, map.get(key)));
					}
				}
				return Obj.of(map);
			}
			case P_ARR: {
				if (!(a instanceof Arr)) throw new IOException("array patch on " + (a == null ? "null" : a.kind()));
				Node[] old = ((Arr) a).items;
				int n = r.readIndex();
				Node[] items = new Node[n];
				int j = 0;
				while (j < n){
					int op = r.readByte();
					if (op == OP_COPY){
						int o = r.readIndex();
						int count = r.readIndex();
						if (o + count > old.length || j + count > n) throw new IOException("bad copy");
						System.arraycopy(old, o, items, j, count);
						j += count;
					} else if (op == OP_PATCH){
						int o = r.readIndex();
						if (o >= old.length) throw new IOException("bad patch index");
						items[j++] = applyDiff(r, old[o]);
					} else if (op == OP_NEW){
						items[j++] = read(r);
					} else {
						throw new IOException("bad array op " + op);
					}
				}
				return new Arr(items);
			}
			case P_INTS: {
				if (!(a instanceof Ints)) throw new IOException("ints patch on wrong node");
				int[] vals = ((Ints) a).values.clone();
				int runs = r.readCount();
				int pos = 0;
				for (int k = 0; k < runs; k++){
					pos += r.readIndex();
					int len = r.readIndex();
					if (pos + len > vals.length) throw new IOException("bad ints run");
					for (int i = pos; i < pos + len; i++) vals[i] = (int) r.readSigned();
					pos += len;
				}
				return new Ints(vals);
			}
			case P_BOOLS: {
				if (!(a instanceof Bools)) throw new IOException("bools patch on wrong node");
				boolean[] vals = ((Bools) a).values.clone();
				int runs = r.readCount();
				int pos = 0;
				for (int k = 0; k < runs; k++){
					pos += r.readIndex();
					int len = r.readIndex();
					if (pos + len > vals.length) throw new IOException("bad bools run");
					for (int i = pos; i < pos + len; i++) vals[i] = !vals[i];
					pos += len;
				}
				return new Bools(vals);
			}
			default:
				throw new IOException("unknown patch " + p);
		}
	}
}
