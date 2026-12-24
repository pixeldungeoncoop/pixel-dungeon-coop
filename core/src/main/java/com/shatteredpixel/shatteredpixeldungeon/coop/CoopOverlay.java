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
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroAction;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.Net;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetClient;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTilemap;
import com.watabou.noosa.ColorBlock;
import com.watabou.noosa.Game;
import com.watabou.noosa.Group;
import com.watabou.utils.PathFinder;
import com.watabou.utils.PointF;

import java.util.Arrays;

/**
 * Shows the turn order on the map (coop only):
 * - during the own turn, the cells the hero can reach before the partner's next turn,
 * - the action the partner has chosen: a small mark on the target cell in the partner's color.
 */
public class CoopOverlay extends Group {

	//kinds of planned actions, also sent to online clients in the state meta
	public static final int PLAN_NONE     = 0;
	public static final int PLAN_MOVE     = 1;
	public static final int PLAN_ATTACK   = 2;
	public static final int PLAN_INTERACT = 3;
	public static final int PLAN_STAIRS   = 4;
	public static final int PLAN_REST     = 5;

	//the range is only shown up to this many steps, more would cover the whole map
	private static final int MAX_STEPS = 8;

	private static final int ATTACK_COLOR   = 0xFF4040;
	private static final int INTERACT_COLOR = 0xFFD040;

	private final Group range = new Group();
	private final Group plans = new Group();

	private String shown = "";

	public CoopOverlay(){
		add(range);
		add(plans);
	}

	//the action a hero is busy with, as {kind, cell}
	public static int[] planOf( Hero h ){
		//chosen just now, the actor thread takes it over between two acts
		Integer pending = CoopRules.pendingPlan(h);
		if (pending != null){
			return pending == h.pos ? new int[]{PLAN_NONE, -1} : new int[]{PLAN_MOVE, pending};
		}
		//a walk the partner's turn cut off keeps its mark until it is resumed or replaced
		HeroAction a = h.curAction != null ? h.curAction : h.lastAction;
		//a walk which reached its goal is over, even if the hero's next turn hasn't cleared it yet
		if (a instanceof HeroAction.Move && a.dst == h.pos) return new int[]{PLAN_NONE, -1};
		if (a instanceof HeroAction.Move)          return new int[]{PLAN_MOVE, a.dst};
		if (a instanceof HeroAction.Attack){
			HeroAction.Attack att = (HeroAction.Attack) a;
			return new int[]{PLAN_ATTACK, att.target != null ? att.target.pos : a.dst};
		}
		if (a instanceof HeroAction.LvlTransition) return new int[]{PLAN_STAIRS, a.dst};
		if (a != null)                             return new int[]{PLAN_INTERACT, a.dst};
		if (h.resting)                             return new int[]{PLAN_REST, h.pos};
		return new int[]{PLAN_NONE, -1};
	}

	//plans of all heroes, flattened as kind, cell, kind, cell... and then 1 for each hero who has already chosen
	public static int[] plans(){
		int[] result = new int[Party.size() * 3];
		for (int i = 0; i < Party.size(); i++){
			int[] p = planOf(Party.get(i));
			result[2*i] = p[0];
			result[2*i+1] = p[1];
			result[2*Party.size() + i] = EarlyChoice.chosen(Party.get(i)) ? 1 : 0;
		}
		return result;
	}

	/**
	 * How many actions the hero gets before the partner acts again, from the shared time line (E3).
	 */
	public static int stepsBeforePartner( Hero hero, Hero partner ){
		return steps(partner.cooldown() - hero.cooldown(), 1f / Math.max(0.01f, hero.speed()));
	}

	/**
	 * The current action, then every further one which starts strictly before the partner's time.
	 * At equal time the hero who acted longer ago goes first (Hero.actedBefore), after a step of
	 * this hero that is always the partner.
	 */
	public static int steps( float gap, float cost ){
		return Math.max(1, (int) Math.ceil(gap / cost - 0.0001f));
	}

	/**
	 * True if the game waits for this hero's input. The ready flag alone isn't enough: with equal time
	 * the partner gives their input before the hero's action is carried out, the flag stays set until then.
	 */
	private static boolean waitingFor( Hero h ){
		if (!h.ready) return false;
		if (Net.isClient()) return NetClient.currentTurn() == Party.indexOf(h);
		return Actor.currentActor() == h;
	}

	@Override
	public synchronized void update() {
		super.update();
		//only a display: an error here must never end the game
		try {
			refresh();
		} catch (Exception e){
			Game.reportException(e);
			clearAll();
		}
	}

	private void refresh(){
		Level level = Dungeon.level;
		Hero viewer = Party.viewer();
		if (level == null || viewer == null || !Party.isCoop()){
			clearAll();
			return;
		}

		//what is shown right now, only rebuilt when this changes
		StringBuilder key = new StringBuilder();
		int steps = 0;
		Hero partner = Party.partnerOf(viewer);
		//only the hero whose turn it is shows its reach, and only on its own player's screen
		boolean myTurn = waitingFor(viewer) && viewer.isAlive() && !viewer.isDowned() && partner != null && Party.isStanding(partner);
		if (myTurn){
			steps = Math.min(MAX_STEPS, stepsBeforePartner(viewer, partner));
			key.append(viewer.pos).append('/').append(steps);
		}
		key.append('|');
		int[] planList = Net.isClient() ? NetClient.plans() : plans();
		for (int i = 0; i < Party.size(); i++){
			Hero h = Party.get(i);
			//the own action is marked like the partner's, each in the player's colour
			if (planList == null || 2*i+1 >= planList.length) continue;
			key.append(i).append(':').append(planList[2*i]).append(',').append(planList[2*i+1]).append(',').append(h.pos).append(';');
		}
		String k = key.toString();
		if (k.equals(shown)) return;
		shown = k;

		range.clear();
		if (myTurn) showRange(level, viewer, steps);

		plans.clear();
		for (int i = 0; i < Party.size(); i++){
			Hero h = Party.get(i);
			if (planList == null || 2*i+1 >= planList.length) continue;
			showPlan(level, h, planList[2*i], planList[2*i+1]);
		}
	}

	private void clearAll(){
		if (!shown.isEmpty()){
			shown = "";
			range.clear();
			plans.clear();
		}
	}

	//cells within reach, only those the players know
	private void showRange( Level level, Hero hero, int steps ){
		boolean[] walkable = new boolean[level.length()];
		for (int i = 0; i < walkable.length; i++){
			walkable[i] = level.passable[i] && (level.visited[i] || level.mapped[i]);
		}
		walkable[hero.pos] = true;
		int[] dist = distances(level, hero.pos, walkable, steps);
		int color = CoopUI.color(hero);
		for (int i = 0; i < walkable.length; i++){
			if (i == hero.pos || dist[i] > steps) continue;
			ColorBlock b = new ColorBlock(DungeonTilemap.SIZE, DungeonTilemap.SIZE, 0xFF000000 | color);
			PointF p = DungeonTilemap.tileToWorld(i);
			b.x = p.x;
			b.y = p.y;
			//the last step before the partner's turn is fainter
			b.alpha(dist[i] == steps ? 0.10f : 0.18f);
			range.add(b);
		}
	}

	/**
	 * Steps from a cell, up to a limit. PathFinder isn't used: its arrays are shared with
	 * the game logic, which may run on the actor thread at the same time.
	 */
	private static int[] distances( Level level, int from, boolean[] walkable, int limit ){
		int len = level.length();
		int[] dist = new int[len];
		Arrays.fill(dist, Integer.MAX_VALUE);
		int[] queue = new int[len];
		int head = 0, tail = 0;
		dist[from] = 0;
		queue[tail++] = from;
		while (head < tail){
			int c = queue[head++];
			if (dist[c] >= limit) continue;
			for (int d : PathFinder.NEIGHBOURS8){
				int n = c + d;
				if (n < 0 || n >= len || !walkable[n] || dist[n] != Integer.MAX_VALUE) continue;
				dist[n] = dist[c] + 1;
				queue[tail++] = n;
			}
		}
		return dist;
	}

	private void showPlan( Level level, Hero h, int kind, int cell ){
		if (kind == PLAN_NONE || cell < 0 || cell >= level.length()) return;
		int color = CoopUI.color(h);

		//small corners around the target cell in the player's color
		PointF p = DungeonTilemap.tileToWorld(cell);
		int s = DungeonTilemap.SIZE;
		float[][] corners = {
				{1, 1, 4, 1}, {1, 1, 1, 4},
				{s - 5, 1, 4, 1}, {s - 2, 1, 1, 4},
				{1, s - 2, 4, 1}, {1, s - 5, 1, 4},
				{s - 5, s - 2, 4, 1}, {s - 2, s - 5, 1, 4}};
		for (float[] e : corners){
			ColorBlock b = new ColorBlock(e[2], e[3], 0xFF000000 | color);
			b.x = p.x + e[0];
			b.y = p.y + e[1];
			b.alpha(0.9f);
			plans.add(b);
		}
		//what the partner does there: a small dot, red for attacks, yellow for items, doors and stairs
		if (kind == PLAN_ATTACK || kind == PLAN_INTERACT || kind == PLAN_STAIRS){
			ColorBlock dot = new ColorBlock(2, 2, 0xFF000000 | (kind == PLAN_ATTACK ? ATTACK_COLOR : INTERACT_COLOR));
			dot.x = p.x + s/2f - 1;
			dot.y = p.y + s/2f - 1;
			plans.add(dot);
		}
	}
}
