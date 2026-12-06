/*
 * Pixel Dungeon
 * Copyright (C) 2012-2015 Oleg Dolya
 *
 * Shattered Pixel Dungeon
 * Copyright (C) 2014-2026 Evan Debenham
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

package com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.coop.Party;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.effects.Speck;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.watabou.utils.PathFinder;
import com.watabou.utils.Random;

public class Swiftness extends Armor.Glyph {

	private static ItemSprite.Glowing YELLOW = new ItemSprite.Glowing( 0xFFFF00 );

	@Override
	public int proc(Armor armor, Char attacker, Char defender, int damage) {
		//no proc effect, triggers in Char.speed()
		return damage;
	}

	public static float speedBoost( Char owner, int level ){
		if (level == -1){
			return 1;
		}

		boolean enemyNear = enemyNear( owner );
		if (enemyNear){
			return 1;
		} else {
			//coop: the light comes from the hero's sprite on every device, see HeroSprite.update
			if (!Party.isCoop() && owner.sprite != null && owner.sprite.visible){
				int particles = 1 + (int)Random.Float(1+level/5f);
				owner.sprite.emitter().startDelayed(Speck.factory(Speck.YELLOW_LIGHT), 0.02f, particles, 0.05f);
			}
			return (1.2f + 0.04f * level) * genericProcChanceMultiplier(owner);
		}
	}

	//an enemy counts as 'near' if they are within a 3-tile passable path of the hero
	//yes this does mean that things like visible trap tiles and chasms count as walls.
	//coop: its own search instead of PathFinder, which the game logic may use at the same time on the actor thread
	private static boolean enemyNear( Char owner ){
		Level level = Dungeon.level;
		if (level == null) return false;
		int[] dist = new int[level.length()];
		java.util.Arrays.fill( dist, Integer.MAX_VALUE );
		int[] queue = new int[level.length()];
		int head = 0, tail = 0;
		dist[owner.pos] = 0;
		queue[tail++] = owner.pos;
		while (head < tail){
			int cell = queue[head++];
			if (dist[cell] >= 3) continue;
			for (int offset : PathFinder.NEIGHBOURS8){
				int next = cell + offset;
				if (next < 0 || next >= level.length() || dist[next] != Integer.MAX_VALUE || !level.passable[next]) continue;
				dist[next] = dist[cell] + 1;
				queue[tail++] = next;
			}
		}
		for (Char ch : Actor.chars()){
			if (ch.alignment == Char.Alignment.ENEMY && ch.pos >= 0 && ch.pos < dist.length && dist[ch.pos] != Integer.MAX_VALUE){
				return true;
			}
		}
		return false;
	}

	//coop: whether the light of the glyph shows around this hero right now
	public static boolean showsLight( Hero hero ){
		return hero.belongings.armor() != null && hero.belongings.armor().hasGlyph( Swiftness.class, hero ) && !enemyNear( hero );
	}

	@Override
	public ItemSprite.Glowing glowing() {
		return YELLOW;
	}

}
