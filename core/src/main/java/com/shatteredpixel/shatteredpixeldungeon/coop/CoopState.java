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
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.Blob;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.abilities.ArmorAbility;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.ClericSpell;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.Weapon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;

/**
 * Run-wide coop bookkeeping which is not tied to a single hero.
 */
public class CoopState {

	//cause of the most recent hero being downed, used for rankings once all heroes are down
	public static Object lastDownedCause;
	//set once the run has been submitted to the rankings, prevents double submission
	public static boolean gameOverSubmitted;

	public static void reset(){
		lastDownedCause = null;
		gameOverSubmitted = false;
	}

	/**
	 * The hero responsible for whatever is happening right now, based on the actor whose
	 * turn is being processed: a hero, or a buff/blob/ally that remembers its hero.
	 */
	public static Hero contextHero(){
		return sourceHero( Actor.currentActor() );
	}

	/**
	 * Resolves a source of damage or effects to the hero who caused it, or null.
	 */
	public static Hero sourceHero( Object src ){
		if (src == null){
			return null;
		} else if (src instanceof Hero){
			return Party.heroes.contains(src) ? (Hero) src : null;
		} else if (src instanceof Item){
			Hero owner = Party.ownerOf((Item) src);
			if (owner == null && Actor.currentActor() instanceof Hero){
				//thrown or otherwise detached items, e.g. missile weapons in flight
				owner = (Hero) Actor.currentActor();
			}
			return owner;
		} else if (src instanceof Buff){
			Buff b = (Buff) src;
			if (b.sourceHeroId != -1) return Party.byId(b.sourceHeroId);
			//buffs on heroes are usually caused by that hero
			if (b.target instanceof Hero) return (Hero) b.target;
			return null;
		} else if (src instanceof Blob){
			Blob b = (Blob) src;
			return b.sourceHeroId != -1 ? Party.byId(b.sourceHeroId) : null;
		} else if (src instanceof Mob){
			Mob m = (Mob) src;
			if (m.summonerId != -1 && m.alignment == Char.Alignment.ALLY) return Party.byId(m.summonerId);
			return null;
		} else if (src instanceof Weapon.Enchantment || src instanceof Armor.Glyph
				|| isHeroAbility(src)){
			//enchantments, spells and abilities act during their hero's turn
			return Actor.currentActor() instanceof Hero ? (Hero) Actor.currentActor() : null;
		}
		return null;
	}

	private static boolean isHeroAbility( Object src ){
		return src instanceof ArmorAbility || src instanceof ClericSpell;
	}

	/**
	 * Called when hero 'helper' heals, shields or buffs hero 'partner'.
	 * The helper becomes a participant in all fights of the partner.
	 */
	public static void onSupport( Hero helper, Hero partner ){
		if (helper == null || partner == null || helper == partner || Dungeon.level == null) return;
		for (Mob m : Dungeon.level.mobs.toArray(new Mob[0])){
			if (m.alignment != Char.Alignment.ENEMY) continue;
			if (m.isParticipant(partner) || (m.isTargeting(partner) && m.state == m.HUNTING)){
				m.addParticipant(helper);
			}
		}
	}

	//true if 'helper' has an active positive buff on 'partner'
	public static boolean supports( Hero helper, Hero partner ){
		if (helper == partner) return false;
		for (Buff b : partner.buffs()){
			if (b.type == Buff.buffType.POSITIVE && b.sourceHeroId == helper.id()){
				return true;
			}
		}
		return false;
	}

}
