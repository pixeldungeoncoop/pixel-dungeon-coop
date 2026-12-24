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

package com.shatteredpixel.shatteredpixeldungeon.coop;

import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;

import java.util.Locale;

/**
 * Every balance value with its range. A game keeps its values in the save (E55). Both difficulties have the
 * same values, they only differ in saving.
 * docs/balancing.md describes what they do.
 */
public enum BalanceParam {

	//Enemies
	MOB_STRENGTH( Group.ENEMIES, 50, 300, 100, Unit.PERCENT ),
	MOB_COUNT( Group.ENEMIES, 50, 300, 100, Unit.PERCENT ),

	//Items
	UPGRADE_MULT( Group.ITEMS, 100, 400, 150, Unit.PERCENT ),
	ITEM_MULT( Group.ITEMS, 100, 400, 150, Unit.PERCENT ),
	FOOD_MULT( Group.ITEMS, 100, 400, 200, Unit.PERCENT ),

	//Downed and revive
	REVIVE_TURNS( Group.REVIVE, 1, 8, 1, Unit.PLAIN ),
	REVIVE_COOLDOWN( Group.REVIVE, 0, 100, 25, Unit.PLAIN ),
	INVOLUNTARY_REVIVE_HP( Group.REVIVE, 5, 50, 10, Unit.PERCENT ),
	EXHAUSTED_DURATION( Group.REVIVE, 10, 150, 50, Unit.PLAIN ),
	EXHAUSTED_DAMAGE( Group.REVIVE, 30, 100, 75, Unit.PERCENT ),
	EXHAUSTED_ACCURACY( Group.REVIVE, 30, 100, 80, Unit.PERCENT ),

	//Moving together
	STAIRS_DISTANCE( Group.TEAM, 1, 6, 2, Unit.PLAIN ),
	PARTNER_DETOUR( Group.TEAM, 0, 8, 2, Unit.PLAIN ),
	PARTNER_DETOUR_NEAR( Group.TEAM, 0, 16, 8, Unit.PLAIN ),
	PARTNER_WAITS( Group.TEAM, 0, 5, 2, Unit.PLAIN ),
	GIVE_TIME( Group.TEAM, 1, 5, 1, Unit.PLAIN ),

	//Tide cistern
	TIDE_EBB( Group.TIDE, 4, 40, 19, Unit.PLAIN ),
	TIDE_STEP( Group.TIDE, 1, 5, 2, Unit.PLAIN ),
	TIDE_HIGH( Group.TIDE, 4, 32, 12, Unit.PLAIN ),
	TIDE_MOBS_MIN( Group.TIDE, 1, 14, 6, Unit.PLAIN ),
	TIDE_MOBS_MAX( Group.TIDE, 1, 16, 8, Unit.PLAIN ),
	TIDE_WEIGHT_CRAB( Group.TIDE, 0, 10, 5, Unit.PLAIN ),
	TIDE_WEIGHT_JELLY( Group.TIDE, 0, 10, 4, Unit.PLAIN ),
	TIDE_WEIGHT_CLAM( Group.TIDE, 0, 10, 2, Unit.PLAIN ),
	TIDE_WEIGHT_SHEPHERD( Group.TIDE, 0, 10, 2, Unit.PLAIN ),
	TIDE_ITEMS_MIN( Group.TIDE, 0, 6, 2, Unit.PLAIN ),
	TIDE_ITEMS_MAX( Group.TIDE, 0, 8, 3, Unit.PLAIN ),
	TIDE_DRIFT_COUNT( Group.TIDE, 0, 10, 4, Unit.PLAIN ),
	TIDE_DRIFT_GOLD_MIN( Group.TIDE, 5, 100, 15, Unit.PLAIN ),
	TIDE_DRIFT_GOLD_MAX( Group.TIDE, 5, 150, 40, Unit.PLAIN ),
	TIDE_CALLED_WATER( Group.TIDE, 2, 20, 10, Unit.PLAIN ),

	//Tide crab
	CRAB_HP( Group.CRAB, 5, 60, 20, Unit.PLAIN ),
	CRAB_DEF( Group.CRAB, 0, 20, 6, Unit.PLAIN ),
	CRAB_ATK( Group.CRAB, 4, 30, 12, Unit.PLAIN ),
	CRAB_DMG_MIN( Group.CRAB, 0, 12, 2, Unit.PLAIN ),
	CRAB_DMG_MAX( Group.CRAB, 1, 20, 6, Unit.PLAIN ),
	CRAB_EXP( Group.CRAB, 1, 15, 4, Unit.PLAIN ),
	CRAB_MAX_LVL( Group.CRAB, 1, 30, 12, Unit.PLAIN ),
	CRAB_DR_WATER_MIN( Group.CRAB, 0, 8, 2, Unit.PLAIN ),
	CRAB_DR_WATER_MAX( Group.CRAB, 0, 12, 5, Unit.PLAIN ),
	CRAB_DR_LAND_MIN( Group.CRAB, 0, 4, 0, Unit.PLAIN ),
	CRAB_DR_LAND_MAX( Group.CRAB, 0, 6, 1, Unit.PLAIN ),
	CRAB_SPEED_WATER( Group.CRAB, 100, 400, 200, Unit.PERCENT ),
	CRAB_SPEED_LAND( Group.CRAB, 25, 100, 50, Unit.PERCENT ),
	CRAB_LOOT( Group.CRAB, 2, 97, 17, Unit.PERCENT ),

	//Bell jelly
	JELLY_HP( Group.JELLY, 2, 40, 12, Unit.PLAIN ),
	JELLY_DEF( Group.JELLY, 0, 20, 4, Unit.PLAIN ),
	JELLY_ATK( Group.JELLY, 4, 30, 14, Unit.PLAIN ),
	JELLY_DMG_MIN( Group.JELLY, 0, 8, 1, Unit.PLAIN ),
	JELLY_DMG_MAX( Group.JELLY, 1, 12, 3, Unit.PLAIN ),
	JELLY_EXP( Group.JELLY, 1, 15, 5, Unit.PLAIN ),
	JELLY_MAX_LVL( Group.JELLY, 1, 30, 12, Unit.PLAIN ),
	JELLY_SPEED( Group.JELLY, 25, 150, 75, Unit.PERCENT ),
	JELLY_SHOCK_MIN( Group.JELLY, 0, 12, 3, Unit.PLAIN ),
	JELLY_SHOCK_MAX( Group.JELLY, 1, 20, 6, Unit.PLAIN ),
	JELLY_CHAIN_MIN( Group.JELLY, 0, 8, 2, Unit.PLAIN ),
	JELLY_CHAIN_MAX( Group.JELLY, 1, 12, 4, Unit.PLAIN ),
	JELLY_DEATH_MIN( Group.JELLY, 0, 8, 1, Unit.PLAIN ),
	JELLY_DEATH_MAX( Group.JELLY, 0, 12, 3, Unit.PLAIN ),
	JELLY_WATER_RANGE( Group.JELLY, 1, 10, 5, Unit.PLAIN ),
	JELLY_CHAIN_RANGE( Group.JELLY, 1, 6, 3, Unit.PLAIN ),

	//Pearl clam
	CLAM_HP( Group.CLAM, 8, 60, 24, Unit.PLAIN ),
	CLAM_DEF( Group.CLAM, 0, 12, 2, Unit.PLAIN ),
	CLAM_ATK( Group.CLAM, 3, 33, 13, Unit.PLAIN ),
	CLAM_DMG_MIN( Group.CLAM, 0, 12, 3, Unit.PLAIN ),
	CLAM_DMG_MAX( Group.CLAM, 1, 20, 6, Unit.PLAIN ),
	CLAM_EXP( Group.CLAM, 1, 15, 6, Unit.PLAIN ),
	CLAM_MAX_LVL( Group.CLAM, 1, 30, 14, Unit.PLAIN ),
	CLAM_DR_MIN( Group.CLAM, 0, 6, 0, Unit.PLAIN ),
	CLAM_DR_MAX( Group.CLAM, 0, 8, 2, Unit.PLAIN ),
	CLAM_OPEN_STAGE( Group.CLAM, 1, 3, 2, Unit.PLAIN ),
	CLAM_RELOAD( Group.CLAM, 1, 5, 2, Unit.PLAIN ),
	CLAM_GOLD_MIN( Group.CLAM, 5, 100, 30, Unit.PLAIN ),
	CLAM_GOLD_MAX( Group.CLAM, 5, 150, 60, Unit.PLAIN ),

	//Silt shepherd
	SHEPHERD_HP( Group.SHEPHERD, 6, 62, 26, Unit.PLAIN ),
	SHEPHERD_DEF( Group.SHEPHERD, 0, 20, 7, Unit.PLAIN ),
	SHEPHERD_ATK( Group.SHEPHERD, 4, 30, 10, Unit.PLAIN ),
	SHEPHERD_DMG_MIN( Group.SHEPHERD, 0, 8, 1, Unit.PLAIN ),
	SHEPHERD_DMG_MAX( Group.SHEPHERD, 1, 12, 3, Unit.PLAIN ),
	SHEPHERD_EXP( Group.SHEPHERD, 1, 15, 6, Unit.PLAIN ),
	SHEPHERD_MAX_LVL( Group.SHEPHERD, 1, 30, 13, Unit.PLAIN ),
	SHEPHERD_COOLDOWN( Group.SHEPHERD, 2, 20, 10, Unit.PLAIN ),
	SHEPHERD_FIRST_CALL( Group.SHEPHERD, 0, 10, 2, Unit.PLAIN ),
	SHEPHERD_RANGE( Group.SHEPHERD, 1, 12, 7, Unit.PLAIN ),
	SHEPHERD_RADIUS( Group.SHEPHERD, 1, 4, 2, Unit.PLAIN ),
	SHEPHERD_KEEP_DISTANCE( Group.SHEPHERD, 0, 6, 3, Unit.PLAIN ),
	SHEPHERD_LOOT( Group.SHEPHERD, 0, 100, 20, Unit.PERCENT );

	public enum Group { ENEMIES, ITEMS, REVIVE, TEAM, TIDE, CRAB, JELLY, CLAM, SHEPHERD }
	public enum Unit { PLAIN, PERCENT }

	//an easy game can be saved by hand, a normal one can't
	public enum Difficulty { EASY, NORMAL }

	public final Group group;
	public final int min, max;
	public final int normal;
	public final Unit unit;

	//the value of the running game
	private int value;

	BalanceParam( Group group, int min, int max, int normal, Unit unit ){
		this.group = group;
		this.min = min;
		this.max = max;
		this.normal = normal;
		this.unit = unit;
		value = normal;
	}

	public int get(){
		return value;
	}

	//a percent value as a factor
	public float factor(){
		return value / 100f;
	}

	public String key(){
		return name().toLowerCase( Locale.ENGLISH );
	}

	//marks games saved with the revive rule of 1 turn / 10 % HP
	private static final String REVIVE_RULE = "coop_bal_revive_rule";

	public static void restoreLegacy( int strength, int count ){
		MOB_STRENGTH.value = Math.max( MOB_STRENGTH.min, Math.min( MOB_STRENGTH.max, strength ) );
		MOB_COUNT.value = Math.max( MOB_COUNT.min, Math.min( MOB_COUNT.max, count ) );
	}

	private static final String SAVING = "coop_saving";
	private static boolean saving = false;

	public static boolean savingAllowed(){
		return saving;
	}

	//the difficulty of the running game
	public static Difficulty difficulty(){
		return saving ? Difficulty.EASY : Difficulty.NORMAL;
	}

	//what players choose for the next new game
	public static void offer( Difficulty difficulty ){
		SPDSettings.put( SAVING, difficulty == Difficulty.EASY );
	}

	public static Difficulty offeredChoice(){
		return SPDSettings.getBoolean( SAVING, false ) ? Difficulty.EASY : Difficulty.NORMAL;
	}

	//a new coop game
	public static void useOffered(){
		useNormal();
		saving = offeredChoice() == Difficulty.EASY;
	}

	public static void useNormal(){
		for (BalanceParam p : values()) p.value = p.normal;
		saving = false;
	}

	//a range out of two values which can be set independently: "at most" never goes below "at least"
	public static int roll( BalanceParam lowest, BalanceParam highest ){
		return Random.NormalIntRange( lowest.get(), Math.max( lowest.get(), highest.get() ) );
	}

	public static void storeInBundle( Bundle bundle ){
		for (BalanceParam p : values()) bundle.put( "coop_bal_" + p.key(), p.value );
		bundle.put( REVIVE_RULE, 2 );
		bundle.put( SAVING, saving );
	}

	//games from before this table know only some values, the others are the normal ones
	public static void restoreFromBundle( Bundle bundle ){
		for (BalanceParam p : values()){
			String key = "coop_bal_" + p.key();
			int stored = bundle.contains( key ) ? bundle.getInt( key ) : p.normal;
			//older games have whole multiples of the items (2 instead of 200 %) and keep what they had
			if (p.group == Group.ITEMS && stored < 10) stored *= 100;
			p.value = Math.max( p.min, Math.min( p.max, stored ) );
		}
		//older games get the new revive rule
		if (!bundle.contains( REVIVE_RULE )){
			REVIVE_TURNS.value = REVIVE_TURNS.normal;
		}
		//older easy games are known by their three times as many items, they can still be saved
		saving = bundle.contains( SAVING ) ? bundle.getBoolean( SAVING ) : ITEM_MULT.value == 300 && FOOD_MULT.value == 300;
	}
}
