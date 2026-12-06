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

import com.shatteredpixel.shatteredpixeldungeon.GamesInProgress;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;

/**
 * All tuning values for coop in one place. These are starting values to be adjusted by playtesting.
 */
public class CoopBalance {

	//all values are in BalanceParam. A new game uses what was chosen in the window, alone the normal values
	public static void startGame(){
		if (GamesInProgress.coopClass != null) BalanceParam.useChosen();
		else BalanceParam.useMedium();
	}

	//coop games from before the sliders had twice the health, in between only these two values existed
	public static void restoreFromBundle( Bundle bundle ){
		BalanceParam.restoreFromBundle( bundle );
		if (!bundle.contains( "coop_bal_mob_strength" )){
			BalanceParam.restoreLegacy( bundle.contains( "coop_mob_strength" ) ? bundle.getInt( "coop_mob_strength" ) : 200,
					bundle.contains( "coop_mob_count" ) ? bundle.getInt( "coop_mob_count" ) : 100 );
		}
	}

	//number of enemies for a floor, scaled like the number of enemies alone
	public static int scaleCount( int count ){
		if (!Party.isCoop() || count <= 0) return count;
		return Math.max( 1, Math.round( count * BalanceParam.MOB_COUNT.factor() ) );
	}

	/**
	 * Every hero who takes part gets the full exp of a kill. With the enemy count slider at 200% each
	 * hero would get twice the exp of a game alone, so the exp of one enemy is divided by the count
	 * factor (E56). Rounded randomly, so that small values don't become 0.
	 */
	public static int scaleExp( int exp ){
		if (!Party.isCoop() || BalanceParam.MOB_COUNT.get() == 100 || exp <= 0) return exp;
		float scaled = exp / BalanceParam.MOB_COUNT.factor();
		int result = (int) scaled;
		if (Random.Float() < scaled - result) result++;
		return result;
	}

	public static int upgradeMult(){
		return Party.isCoop() ? BalanceParam.UPGRADE_MULT.get() : 1;
	}

	public static int itemMult(){
		return Party.isCoop() ? BalanceParam.ITEM_MULT.get() : 1;
	}

	public static int foodMult(){
		return Party.isCoop() ? BalanceParam.FOOD_MULT.get() : 1;
	}

	/**
	 * Scales the health of an enemy that is generated or respawned in coop (E13, E35).
	 * Only done when the enemy enters the level, never in constructors, so that clones
	 * (e.g. a splitting swarm) keep the health they are given. Allies are never scaled.
	 */
	public static void scaleMob( Mob m ){
		if (!Party.isCoop() || m.coopScaled || m.alignment == Char.Alignment.ALLY) return;
		float mult = Char.hasProp(m, Char.Property.BOSS) ? m.coopBossHpMult() : mobHpMult();
		float hpPercent = m.HT > 0 ? m.HP / (float) m.HT : 1f;
		m.HT = Math.round(m.HT * mult);
		m.HP = Math.max(1, Math.round(m.HT * hpPercent));
		m.coopScaled = true;
		m.coopHpMult = mult;
	}

	public static float mobHpMult(){
		return Party.isCoop() ? BalanceParam.MOB_STRENGTH.factor() : 1f;
	}

	//bosses follow the same slider
	public static float bossHpMult(){
		return mobHpMult();
	}
}
