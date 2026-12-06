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

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.TreeMap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class StateTreeTest {

	private final java.util.Random rnd = new java.util.Random(1234);

	private static final String[] KEYS = {"id", "pos", "HP", "time", "name", "buffs", "items", "map", "visited", "a", "b", "c"};
	private static final String[] CLASSES = {"game.Rat", "game.Gnoll", "game.Heap", "game.Potion", "game.Fire"};

	private StateTree.Node randomValue(){
		switch (rnd.nextInt(7)){
			case 0: return StateTree.Value.NULL_VALUE;
			case 1: return StateTree.Value.ofBool(rnd.nextBoolean());
			case 2: return StateTree.Value.ofInt(rnd.nextInt(2000) - 1000);
			case 3: return StateTree.Value.ofLong(rnd.nextLong());
			case 4: return StateTree.Value.ofFloat(rnd.nextFloat() * 100);
			case 5: return StateTree.Value.ofDouble(rnd.nextDouble());
			default: return StateTree.Value.ofString("s" + rnd.nextInt(20));
		}
	}

	private StateTree.Node randomNode( int depth ){
		int k = depth <= 0 ? 0 : rnd.nextInt(6);
		switch (k){
			case 0: return randomValue();
			case 1: return randomObj(depth);
			case 2: {
				int n = rnd.nextInt(6);
				StateTree.Node[] items = new StateTree.Node[n];
				boolean actors = rnd.nextBoolean();
				for (int i = 0; i < n; i++) items[i] = actors ? actor(i + 1, depth) : randomNode(depth - 1);
				return new StateTree.Arr(items);
			}
			case 3: {
				int[] v = new int[rnd.nextInt(300)];
				for (int i = 0; i < v.length; i++) v[i] = rnd.nextInt(40);
				return new StateTree.Ints(v);
			}
			case 4: {
				boolean[] v = new boolean[rnd.nextInt(300)];
				for (int i = 0; i < v.length; i++) v[i] = rnd.nextBoolean();
				return new StateTree.Bools(v);
			}
			default: return randomObj(depth);
		}
	}

	private StateTree.Node actor( int id, int depth ){
		TreeMap<String, StateTree.Node> m = new TreeMap<>();
		m.put("id", StateTree.Value.ofInt(id));
		m.put("__className", StateTree.Value.ofString(CLASSES[rnd.nextInt(CLASSES.length)]));
		m.put("pos", StateTree.Value.ofInt(rnd.nextInt(1000)));
		if (depth > 0) m.put("buffs", randomNode(depth - 1));
		return StateTree.Obj.of(m);
	}

	private StateTree.Obj randomObj( int depth ){
		TreeMap<String, StateTree.Node> m = new TreeMap<>();
		int n = rnd.nextInt(6);
		for (int i = 0; i < n; i++) m.put(KEYS[rnd.nextInt(KEYS.length)], randomNode(depth - 1));
		return StateTree.Obj.of(m);
	}

	//a modified copy, as a game turn would produce it
	private StateTree.Node mutate( StateTree.Node n, int depth ){
		if (rnd.nextInt(4) == 0) return n;
		switch (n.kind()){
			case StateTree.OBJECT: {
				TreeMap<String, StateTree.Node> m = ((StateTree.Obj) n).toMap();
				ArrayList<String> keys = new ArrayList<>(m.keySet());
				for (String key : keys){
					int r = rnd.nextInt(10);
					if (r == 0) m.remove(key);
					else if (r < 4) m.put(key, mutate(m.get(key), depth - 1));
				}
				if (rnd.nextInt(3) == 0) m.put(KEYS[rnd.nextInt(KEYS.length)], randomNode(Math.max(0, depth - 1)));
				return StateTree.Obj.of(m);
			}
			case StateTree.ARRAY: {
				StateTree.Arr a = (StateTree.Arr) n;
				ArrayList<StateTree.Node> items = new ArrayList<>();
				for (int i = 0; i < a.size(); i++){
					int r = rnd.nextInt(8);
					if (r == 0) continue;
					items.add(r < 3 ? mutate(a.get(i), depth - 1) : a.get(i));
				}
				if (rnd.nextBoolean()) items.add(rnd.nextInt(items.size() + 1), actor(100 + rnd.nextInt(100), 1));
				if (items.size() > 1 && rnd.nextBoolean()){
					StateTree.Node first = items.remove(0);
					items.add(first);
				}
				return new StateTree.Arr(items.toArray(new StateTree.Node[0]));
			}
			case StateTree.INTS: {
				StateTree.Ints a = (StateTree.Ints) n;
				int[] v = new int[a.size()];
				for (int i = 0; i < v.length; i++) v[i] = rnd.nextInt(30) == 0 ? rnd.nextInt(40) : a.get(i);
				return new StateTree.Ints(v);
			}
			case StateTree.BOOLS: {
				StateTree.Bools a = (StateTree.Bools) n;
				boolean[] v = new boolean[a.size()];
				for (int i = 0; i < v.length; i++) v[i] = rnd.nextInt(30) == 0 ? !a.get(i) : a.get(i);
				return new StateTree.Bools(v);
			}
			default:
				return randomValue();
		}
	}

	@Test
	public void diffRoundTrip() throws IOException {
		StateTree.StringTable sendTable = new StateTree.StringTable();
		StateTree.StringTable recvTable = new StateTree.StringTable();
		for (int run = 0; run < 300; run++){
			StateTree.Node a = randomObj(5);
			StateTree.Node mirror = a;
			//a chain of turns, like the host sends them
			for (int turn = 0; turn < 10; turn++){
				StateTree.Node b = mutate(a, 5);
				StateTree.Writer w = new StateTree.Writer(sendTable);
				StateTree.writeDiff(w, a, b);
				StateTree.Reader r = new StateTree.Reader(w.toByteArray(), recvTable);
				StateTree.Node patched = StateTree.applyDiff(r, mirror);
				assertFalse("all data used", r.hasMore());
				assertEquals(b, patched);
				assertEquals(StateTree.checksum(b), StateTree.checksum(patched));
				a = b;
				mirror = patched;
			}
		}
	}

	@Test
	public void skippedDiffKeepsTablesInStep() throws IOException {
		StateTree.StringTable sendTable = new StateTree.StringTable();
		StateTree.StringTable recvTable = new StateTree.StringTable();
		for (int run = 0; run < 200; run++){
			StateTree.Node a = randomObj(5);
			StateTree.Node b = mutate(a, 5);
			StateTree.Node c = mutate(b, 5);
			StateTree.Writer w1 = new StateTree.Writer(sendTable);
			StateTree.writeDiff(w1, a, b);
			StateTree.Writer w2 = new StateTree.Writer(sendTable);
			StateTree.writeDiff(w2, b, c);

			//the receiver can't apply the first diff, but must still learn its strings
			StateTree.Reader r1 = new StateTree.Reader(w1.toByteArray(), recvTable);
			StateTree.skipDiff(r1);
			assertFalse(r1.hasMore());
			StateTree.Reader r2 = new StateTree.Reader(w2.toByteArray(), recvTable);
			assertEquals(c, StateTree.applyDiff(r2, b));
		}
	}

	@Test
	public void unchangedPartsAreShared() throws IOException {
		TreeMap<String, StateTree.Node> m = new TreeMap<>();
		StateTree.Node big = randomObj(4);
		m.put("level", big);
		m.put("hero", StateTree.Value.ofInt(1));
		StateTree.Obj a = StateTree.Obj.of(m);
		m.put("hero", StateTree.Value.ofInt(2));
		StateTree.Obj b = StateTree.Obj.of(m);

		StateTree.Writer w = new StateTree.Writer(null);
		StateTree.writeDiff(w, a, b);
		assertTrue("small diff: " + w.length(), w.length() < 12);
		StateTree.Obj patched = (StateTree.Obj) StateTree.applyDiff(new StateTree.Reader(w.toByteArray(), null), a);
		assertSame(big, patched.get("level"));
	}

	@Test
	public void canonicalRoundTrip() throws IOException {
		for (int run = 0; run < 200; run++){
			StateTree.Node a = randomObj(5);
			byte[] bytes = StateTree.canonical(a);
			StateTree.Node b = StateTree.read(new StateTree.Reader(bytes, null));
			assertEquals(a, b);
			assertEquals(StateTree.checksum(a), StateTree.checksum(bytes));
		}
	}

	@Test
	public void bundleRoundTrip() {
		Bundle bundle = new Bundle();
		bundle.put("i", 5);
		bundle.put("l", 1L << 40);
		bundle.put("f", 0.25f);
		bundle.put("s", "text");
		bundle.put("ints", new int[]{1, 2, 3});
		bundle.put("bools", new boolean[]{true, false});
		bundle.put("strings", new String[]{"a", "b"});
		Bundle inner = new Bundle();
		inner.put("x", 1);
		bundle.put("inner", inner);

		StateTree.Node tree = bundle.toTree();
		Bundle copy = Bundle.fromTree(tree);
		assertEquals(tree, copy.toTree());
		assertEquals(5, copy.getInt("i"));
		assertEquals(1L << 40, copy.getLong("l"));
		assertEquals(0.25f, copy.getFloat("f"), 0f);
		assertEquals("text", copy.getString("s"));
		assertEquals(3, copy.getIntArray("ints")[2]);
		assertFalse(copy.getBooleanArray("bools")[1]);
		assertEquals("b", copy.getStringArray("strings")[1]);
		assertEquals(1, copy.getBundle("inner").getInt("x"));
	}

	@Test
	public void typicalTurnIsSmall() {
		//a level with 2500 cells and 20 monsters, one monster moves and a few cells are explored
		TreeMap<String, StateTree.Node> lvl = new TreeMap<>();
		int[] map = new int[2500];
		boolean[] visited = new boolean[2500];
		lvl.put("map", new StateTree.Ints(map));
		lvl.put("visited", new StateTree.Bools(visited));
		StateTree.Node[] mobs = new StateTree.Node[20];
		for (int i = 0; i < mobs.length; i++) mobs[i] = actor(i + 10, 1);
		lvl.put("mobs", new StateTree.Arr(mobs));
		StateTree.Obj a = StateTree.Obj.of(lvl);

		boolean[] visited2 = visited.clone();
		for (int i = 300; i < 306; i++) visited2[i] = true;
		StateTree.Node[] mobs2 = mobs.clone();
		TreeMap<String, StateTree.Node> moved = ((StateTree.Obj) mobs[3]).toMap();
		moved.put("pos", StateTree.Value.ofInt(77));
		mobs2[3] = StateTree.Obj.of(moved);
		lvl.put("visited", new StateTree.Bools(visited2));
		lvl.put("mobs", new StateTree.Arr(mobs2));
		StateTree.Obj b = StateTree.Obj.of(lvl);

		StateTree.Writer w = new StateTree.Writer(new StateTree.StringTable());
		StateTree.writeDiff(w, a, b);
		assertTrue("diff size " + w.length(), w.length() < 60);
	}
}
