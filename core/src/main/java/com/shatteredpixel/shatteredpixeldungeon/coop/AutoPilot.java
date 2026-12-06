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

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.Net;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetClient;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.WndRemote;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.InventoryPane;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndGame;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndOptions;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndUpgrade;
import com.watabou.noosa.Game;
import com.watabou.utils.PathFinder;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;

/**
 * Testing only (debug builds): plays the own hero of this device through the normal inputs, so that
 * on the client everything really goes over the network. Each turn: fight enemies in sight, drink
 * potions and read scrolls, pick up items and open chests, explore, and at last hunt the remaining
 * enemies of the level. Windows (item choice, questions) are answered with the first option.
 * Switched on with -Dspd.coop.autopilot=true or from the coop debug menu.
 */
public class AutoPilot {

	public static boolean on = Boolean.getBoolean("spd.coop.autopilot");

	private static final float STEP = 0.3f;
	private static float wait = 0;

	//targets which didn't bring the hero anywhere are skipped for a while
	private static final HashMap<Integer, Integer> tries = new HashMap<>();
	//cell -> time until which it is skipped
	private static final HashMap<Integer, Long> skipUntil = new HashMap<>();
	private static int lastPos = -1, lastTarget = -1;
	private static int lastDepth = -1;

	//remote windows: the next button to try
	private static final HashMap<WndRemote, Integer> remoteTries = new HashMap<>();

	private static boolean doneReported = false;

	public static void update(){
		if (!on || !Party.isCoop() || !(ShatteredPixelDungeon.scene() instanceof GameScene)) return;
		wait -= Game.elapsed;
		if (wait > 0) return;
		wait = STEP;

		Hero me = Party.viewer();
		if (me == null || !me.isAlive() || Dungeon.level == null) return;
		if (Dungeon.depth != lastDepth){
			lastDepth = Dungeon.depth;
			skipUntil.clear();
			tries.clear();
			doneReported = false;
		}

		if (answerWindows(me)) return;
		if (!me.ready || me.isDowned()) return;
		//only when the game really waits for this hero ("ready" can be left over while the partner acts)
		if (Net.isHost() && (Actor.currentActor() != me || !Actor.threadWaiting())) return;
		if (Net.isClient() && NetClient.currentTurn() != Net.localHeroIndex) return;
		//without the partner the game waits, inputs would only seem to fail
		if (Net.isHost() && !com.shatteredpixel.shatteredpixeldungeon.coop.net.NetHost.clientWelcomed) return;
		if (GameScene.cellPromptActive()){
			//a target is wanted: the nearest enemy, else the hero's own cell
			Mob m = nearestEnemy(me, true);
			GameScene.handleCell(m != null ? m.pos : me.pos);
			return;
		}

		//did the last target bring the hero closer? Otherwise it is skipped for a while
		if (lastTarget != -1 && me.pos == lastPos){
			int n = tries.containsKey(lastTarget) ? tries.get(lastTarget) + 1 : 1;
			tries.put(lastTarget, n);
			if (n >= 3){
				skipUntil.put(lastTarget, System.currentTimeMillis() + 20000);
				tries.remove(lastTarget);
			}
		} else if (me.pos != lastPos){
			//the hero got somewhere: what was out of reach may be reachable now
			skipUntil.clear();
			tries.clear();
		}
		lastPos = me.pos;
		lastTarget = -1;

		//1. enemies in sight
		Mob enemy = nearestEnemy(me, true);
		if (enemy != null){
			go(enemy.pos);
			return;
		}

		//2. unknown potions and scrolls: drink and read them all
		for (Item i : me.belongings.backpack.items){
			if (i instanceof Potion){
				CoopInput.item(i, Potion.AC_DRINK);
				return;
			}
			if (i instanceof Scroll){
				CoopInput.item(i, Scroll.AC_READ);
				return;
			}
		}

		//3. items and chests
		int heap = nearestHeap(me);
		if (heap != -1){
			go(heap);
			return;
		}

		//4. explore
		int unexplored = nearestUnexplored(me);
		if (unexplored != -1){
			go(unexplored);
			return;
		}

		//5. the remaining enemies of the level
		enemy = nearestEnemy(me, false);
		if (enemy != null){
			go(enemy.pos);
			return;
		}

		if (!doneReported){
			doneReported = true;
			GLog.p("Autopilot: level " + Dungeon.depth + " done (nothing left to explore, no enemies left)");
		}
	}

	private static void go( int cell ){
		lastTarget = cell;
		Level l = Dungeon.level;
		Net.debug("autopilot " + Party.indexOf(Party.viewer()) + " at " + Party.viewer().pos + " -> " + cell
				+ " (terrain " + l.map[cell] + ", visited " + l.visited[cell] + ", mapped " + l.mapped[cell]
				+ ", passable " + l.passable[cell] + ", width " + l.width() + ")");
		CoopInput.cell(cell);
	}

	//leaves out a target for a while (also for scripts through DebugApi)
	static void skip( int cell ){
		skipUntil.put(cell, System.currentTimeMillis() + 60000);
	}

	private static boolean skipped( int cell ){
		Long until = skipUntil.get(cell);
		return until != null && until > System.currentTimeMillis();
	}

	private static boolean hostile( Mob m ){
		return m.alignment == Char.Alignment.ENEMY && m.isAlive() && !skipped(m.pos);
	}

	static Mob nearestEnemy( Hero me, boolean inSight ){
		Mob best = null;
		int bestDist = Integer.MAX_VALUE;
		for (Mob m : Dungeon.level.mobs.toArray(new Mob[0])){
			if (!hostile(m)) continue;
			if (inSight && (me.fieldOfView == null || m.pos >= me.fieldOfView.length || !me.fieldOfView[m.pos])) continue;
			int d = Dungeon.level.distance(me.pos, m.pos);
			if (d < bestDist){
				bestDist = d;
				best = m;
			}
		}
		return best;
	}

	static int nearestHeap( Hero me ){
		Level level = Dungeon.level;
		int[] dist = distances(me);
		int best = -1;
		for (Heap h : level.heaps.valueList()){
			if (h == null || h.isEmpty() || skipped(h.pos)) continue;
			//shops and locked chests need gold or a key
			if (h.type == Heap.Type.FOR_SALE || h.type == Heap.Type.LOCKED_CHEST || h.type == Heap.Type.CRYSTAL_CHEST) continue;
			if (!level.visited[h.pos] && !level.mapped[h.pos]) continue;
			if (dist[h.pos] < 0) continue;
			if (best == -1 || dist[h.pos] < dist[best]) best = h.pos;
		}
		return best;
	}

	//the nearest known cell next to an unknown one
	static int nearestUnexplored( Hero me ){
		Level level = Dungeon.level;
		int[] dist = distances(me);
		int best = -1;
		for (int c = 0; c < level.length(); c++){
			if (dist[c] <= 0 || skipped(c)) continue;
			boolean edge = false;
			for (int o : PathFinder.NEIGHBOURS8){
				int n = c + o;
				if (n < 0 || n >= level.length()) continue;
				if (!level.visited[n] && !level.mapped[n] && !level.solid[n]) edge = true;
			}
			if (edge && (best == -1 || dist[c] < dist[best])) best = c;
		}
		return best;
	}

	//steps from the hero over known, walkable cells; -1 where it can't go
	static int[] distances( Hero me ){
		Level level = Dungeon.level;
		int len = level.length();
		int[] dist = new int[len];
		java.util.Arrays.fill(dist, -1);
		ArrayDeque<Integer> queue = new ArrayDeque<>();
		dist[me.pos] = 0;
		queue.add(me.pos);
		while (!queue.isEmpty()){
			int c = queue.poll();
			for (int o : PathFinder.NEIGHBOURS8){
				int n = c + o;
				if (n < 0 || n >= len || dist[n] != -1) continue;
				if (!level.passable[n] && !level.avoid[n]) continue;
				if (!level.visited[n] && !level.mapped[n]) continue;
				if (!level.adjacent(c, n)) continue;
				dist[n] = dist[c] + 1;
				queue.add(n);
			}
		}
		return dist;
	}

	//answers the top window, true if one was open
	static boolean answerWindows( Hero me ){
		//the large interface asks for items in the inventory pane instead of a window
		WndBag.ItemSelector paneSel = InventoryPane.activeSelector();
		if (paneSel != null){
			Item pick = null;
			for (Item i : new ArrayList<>(me.belongings.backpack.items)){
				if (paneSel.itemSelectable(i)){ pick = i; break; }
			}
			if (pick == null){
				for (Item i : me.belongings){
					if (paneSel.itemSelectable(i)){ pick = i; break; }
				}
			}
			InventoryPane.choose(pick);
			return true;
		}
		Window top = GameScene.topWindow();
		if (top == null) return false;
		//the game menu was opened by the person watching: pause until it is closed
		if (top instanceof WndGame) return true;

		if (top instanceof WndBag && ((WndBag) top).getSelector() != null){
			WndBag.ItemSelector sel = ((WndBag) top).getSelector();
			ArrayList<Item> items = new ArrayList<>(me.belongings.backpack.items);
			for (Item i : items){
				if (sel.itemSelectable(i)){
					top.hide();
					sel.onSelect(i);
					return true;
				}
			}
			top.hide();
			sel.onSelect(null);
		} else if (top instanceof WndUpgrade){
			//the preview of a scroll of upgrade: upgrade
			((WndUpgrade) top).confirm();
		} else if (top instanceof WndOptions){
			((WndOptions) top).choose(0);
		} else if (top instanceof WndRemote){
			//a window of the host for this player: try its buttons one after another
			WndRemote r = (WndRemote) top;
			int next = remoteTries.containsKey(r) ? remoteTries.get(r) : 0;
			remoteTries.put(r, next + 1);
			if (!r.clickButton(next)) r.onBackPressed();
		} else {
			top.onBackPressed();
		}
		return true;
	}
}
