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

import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTeleportation;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.watabou.utils.BArray;
import com.watabou.utils.PathFinder;
import com.watabou.utils.Random;

import java.util.ArrayList;

/**
 * Placement of heroes when switching or entering levels.
 */
public class CoopLevels {

	//set when loading a saved game, partners keep their saved positions
	public static boolean keepPartnerPositions = false;

	public static boolean validHeroPos( Level level, int pos, Hero h ){
		if (pos < 0 || pos >= level.length()) return false;
		if (level.solid[pos] || level.invalidHeroPos(pos)) return false;
		if (!level.passable[pos] && !level.avoid[pos]) return false;
		for (Hero other : Party.heroes){
			if (other != h && other.pos == pos) return false;
		}
		return true;
	}

	private static boolean freeForHero( Level level, int pos, Hero h ){
		if (!validHeroPos(level, pos, h)) return false;
		if (level.avoid[pos] || level.pit[pos]) return false;
		if (level.traps.get(pos) != null && level.traps.get(pos).active) return false;
		for (Mob m : level.mobs){
			if (m.pos == pos) return false;
		}
		return true;
	}

	//finds the closest free cell to pos, adjacent cells are preferred
	public static int cellNear( Level level, int pos, Hero h ){
		ArrayList<Integer> candidates = new ArrayList<>();
		for (int i : PathFinder.NEIGHBOURS8){
			int cell = pos + i;
			if (cell >= 0 && cell < level.length() && freeForHero(level, cell, h)){
				candidates.add(cell);
			}
		}
		if (!candidates.isEmpty()){
			return Random.element(candidates);
		}

		//search outwards over passable terrain
		PathFinder.buildDistanceMap(pos, BArray.or(level.passable, level.avoid, null));
		int best = -1;
		for (int i = 0; i < level.length(); i++){
			if (PathFinder.distance[i] == Integer.MAX_VALUE || i == pos) continue;
			if (freeForHero(level, i, h) && (best == -1 || PathFinder.distance[i] < PathFinder.distance[best])){
				best = i;
			}
		}
		return best != -1 ? best : pos;
	}

	//true if the given cell is occupied by a hero
	public static boolean heroOn( int pos ){
		return Party.heroAt(pos) != null;
	}

	/**
	 * Coop: when a hero teleports themself on the same floor, a partner standing or lying right next to
	 * their previous position comes along and lands next to them (E44).
	 */
	public static void bringAdjacentPartners( Char ch, int oldPos ){
		if (!(ch instanceof Hero) || !Party.isCoop() || !ScrollOfTeleportation.bringPartners) return;
		Hero hero = (Hero) ch;
		if (oldPos == hero.pos) return;
		for (Hero partner : Party.heroes){
			if (partner == hero || !Dungeon.level.adjacent(partner.pos, oldPos)) continue;
			int cell = cellNear(Dungeon.level, hero.pos, partner);
			if (cell == hero.pos) continue;
			if (partner.isDowned()){
				partner.pos = cell;
				if (partner.sprite != null){
					partner.sprite.place(cell);
					partner.sprite.die();
				}
			} else {
				ScrollOfTeleportation.appear(partner, cell);
				Dungeon.level.occupyCell(partner);
				partner.interrupt();
			}
		}
	}

	public static boolean isDownedHero( Char ch ){
		return ch instanceof Hero && ((Hero) ch).isDowned();
	}

	/**
	 * Moves a downed hero out of the way of a character stepping onto their cell.
	 * The downed hero takes the character's previous position, without triggering the terrain.
	 */
	public static void swapWithDowned( Char mover, Hero downed ){
		int from = mover.pos;
		int to = downed.pos;
		downed.pos = from;
		if (downed.sprite != null){
			if (Dungeon.level.heroFOV[from] || Dungeon.level.heroFOV[to]) {
				downed.sprite.move(to, from);
			} else {
				downed.sprite.place(from);
			}
			//keep showing the downed pose after moving
			downed.sprite.die();
		}
	}
}
