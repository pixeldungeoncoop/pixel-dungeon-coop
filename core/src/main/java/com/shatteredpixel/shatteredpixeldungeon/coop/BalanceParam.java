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
 * Every balance value, with its range and the three difficulties. Medium are the normal values.
 * The window (WndCoopBalance) is built from this table, a game keeps its values in the save (E55).
 * docs/balancing.md describes what they do.
 */
public enum BalanceParam {

	//Enemies
	MOB_STRENGTH( Group.ENEMIES, 50, 300, 25, 75, 100, 150, Unit.PERCENT ),
	MOB_COUNT( Group.ENEMIES, 50, 300, 25, 75, 100, 125, Unit.PERCENT ),

	//Items
	UPGRADE_MULT( Group.ITEMS, 1, 4, 1, 3, 2, 2, Unit.TIMES ),
	ITEM_MULT( Group.ITEMS, 1, 4, 1, 3, 2, 2, Unit.TIMES ),
	FOOD_MULT( Group.ITEMS, 1, 4, 1, 3, 2, 2, Unit.TIMES ),

	//Downed and revive
	REVIVE_TURNS( Group.REVIVE, 1, 8, 1, 1, 1, 1, Unit.PLAIN ),
	REVIVE_COOLDOWN( Group.REVIVE, 0, 100, 5, 25, 25, 25, Unit.PLAIN ),
	INVOLUNTARY_REVIVE_HP( Group.REVIVE, 5, 50, 5, 20, 10, 5, Unit.PERCENT ),
	EXHAUSTED_DURATION( Group.REVIVE, 10, 150, 10, 30, 50, 80, Unit.PLAIN ),
	EXHAUSTED_DAMAGE( Group.REVIVE, 30, 100, 5, 90, 75, 60, Unit.PERCENT ),
	EXHAUSTED_ACCURACY( Group.REVIVE, 30, 100, 5, 90, 80, 65, Unit.PERCENT ),

	//Moving together
	STAIRS_DISTANCE( Group.TEAM, 1, 6, 1, 3, 2, 1, Unit.PLAIN ),
	PARTNER_DETOUR( Group.TEAM, 0, 8, 1, 2, 2, 2, Unit.PLAIN ),
	PARTNER_DETOUR_NEAR( Group.TEAM, 0, 16, 2, 8, 8, 8, Unit.PLAIN ),
	PARTNER_WAITS( Group.TEAM, 0, 5, 1, 2, 2, 2, Unit.PLAIN ),
	GIVE_TIME( Group.TEAM, 1, 5, 1, 1, 1, 1, Unit.PLAIN ),

	//Tide cistern
	TIDE_EBB( Group.TIDE, 4, 40, 3, 25, 19, 13, Unit.PLAIN ),
	TIDE_STEP( Group.TIDE, 1, 5, 1, 3, 2, 2, Unit.PLAIN ),
	TIDE_HIGH( Group.TIDE, 4, 32, 4, 8, 12, 16, Unit.PLAIN ),
	TIDE_MOBS_MIN( Group.TIDE, 1, 14, 1, 5, 6, 8, Unit.PLAIN ),
	TIDE_MOBS_MAX( Group.TIDE, 1, 16, 1, 6, 8, 10, Unit.PLAIN ),
	TIDE_WEIGHT_CRAB( Group.TIDE, 0, 10, 1, 6, 5, 4, Unit.PLAIN ),
	TIDE_WEIGHT_JELLY( Group.TIDE, 0, 10, 1, 3, 4, 4, Unit.PLAIN ),
	TIDE_WEIGHT_CLAM( Group.TIDE, 0, 10, 1, 1, 2, 3, Unit.PLAIN ),
	TIDE_WEIGHT_SHEPHERD( Group.TIDE, 0, 10, 1, 2, 2, 3, Unit.PLAIN ),
	TIDE_ITEMS_MIN( Group.TIDE, 0, 6, 1, 3, 2, 1, Unit.PLAIN ),
	TIDE_ITEMS_MAX( Group.TIDE, 0, 8, 1, 4, 3, 2, Unit.PLAIN ),
	TIDE_DRIFT_COUNT( Group.TIDE, 0, 10, 1, 6, 4, 2, Unit.PLAIN ),
	TIDE_DRIFT_GOLD_MIN( Group.TIDE, 5, 100, 5, 20, 15, 10, Unit.PLAIN ),
	TIDE_DRIFT_GOLD_MAX( Group.TIDE, 5, 150, 5, 50, 40, 25, Unit.PLAIN ),
	TIDE_CALLED_WATER( Group.TIDE, 2, 20, 2, 6, 10, 14, Unit.PLAIN ),

	//Tide crab
	CRAB_HP( Group.CRAB, 5, 60, 5, 15, 20, 25, Unit.PLAIN ),
	CRAB_DEF( Group.CRAB, 0, 20, 1, 4, 6, 8, Unit.PLAIN ),
	CRAB_ATK( Group.CRAB, 4, 30, 2, 10, 12, 16, Unit.PLAIN ),
	CRAB_DMG_MIN( Group.CRAB, 0, 12, 1, 1, 2, 3, Unit.PLAIN ),
	CRAB_DMG_MAX( Group.CRAB, 1, 20, 1, 4, 6, 8, Unit.PLAIN ),
	CRAB_EXP( Group.CRAB, 1, 15, 1, 4, 4, 4, Unit.PLAIN ),
	CRAB_MAX_LVL( Group.CRAB, 1, 30, 1, 12, 12, 12, Unit.PLAIN ),
	CRAB_DR_WATER_MIN( Group.CRAB, 0, 8, 1, 1, 2, 3, Unit.PLAIN ),
	CRAB_DR_WATER_MAX( Group.CRAB, 0, 12, 1, 3, 5, 7, Unit.PLAIN ),
	CRAB_DR_LAND_MIN( Group.CRAB, 0, 4, 1, 0, 0, 1, Unit.PLAIN ),
	CRAB_DR_LAND_MAX( Group.CRAB, 0, 6, 1, 1, 1, 2, Unit.PLAIN ),
	CRAB_SPEED_WATER( Group.CRAB, 100, 400, 25, 150, 200, 250, Unit.PERCENT ),
	CRAB_SPEED_LAND( Group.CRAB, 25, 100, 25, 50, 50, 75, Unit.PERCENT ),
	CRAB_LOOT( Group.CRAB, 2, 97, 5, 27, 17, 12, Unit.PERCENT ),

	//Bell jelly
	JELLY_HP( Group.JELLY, 2, 40, 2, 10, 12, 16, Unit.PLAIN ),
	JELLY_DEF( Group.JELLY, 0, 20, 1, 3, 4, 6, Unit.PLAIN ),
	JELLY_ATK( Group.JELLY, 4, 30, 2, 12, 14, 16, Unit.PLAIN ),
	JELLY_DMG_MIN( Group.JELLY, 0, 8, 1, 1, 1, 2, Unit.PLAIN ),
	JELLY_DMG_MAX( Group.JELLY, 1, 12, 1, 2, 3, 4, Unit.PLAIN ),
	JELLY_EXP( Group.JELLY, 1, 15, 1, 5, 5, 5, Unit.PLAIN ),
	JELLY_MAX_LVL( Group.JELLY, 1, 30, 1, 12, 12, 12, Unit.PLAIN ),
	JELLY_SPEED( Group.JELLY, 25, 150, 25, 50, 75, 100, Unit.PERCENT ),
	JELLY_SHOCK_MIN( Group.JELLY, 0, 12, 1, 2, 3, 4, Unit.PLAIN ),
	JELLY_SHOCK_MAX( Group.JELLY, 1, 20, 1, 4, 6, 9, Unit.PLAIN ),
	JELLY_CHAIN_MIN( Group.JELLY, 0, 8, 1, 1, 2, 3, Unit.PLAIN ),
	JELLY_CHAIN_MAX( Group.JELLY, 1, 12, 1, 3, 4, 6, Unit.PLAIN ),
	JELLY_DEATH_MIN( Group.JELLY, 0, 8, 1, 0, 1, 2, Unit.PLAIN ),
	JELLY_DEATH_MAX( Group.JELLY, 0, 12, 1, 2, 3, 5, Unit.PLAIN ),
	JELLY_WATER_RANGE( Group.JELLY, 1, 10, 1, 4, 5, 6, Unit.PLAIN ),
	JELLY_CHAIN_RANGE( Group.JELLY, 1, 6, 1, 2, 3, 4, Unit.PLAIN ),

	//Pearl clam
	CLAM_HP( Group.CLAM, 8, 60, 4, 16, 24, 32, Unit.PLAIN ),
	CLAM_DEF( Group.CLAM, 0, 12, 1, 1, 2, 3, Unit.PLAIN ),
	CLAM_ATK( Group.CLAM, 3, 33, 2, 11, 13, 17, Unit.PLAIN ),
	CLAM_DMG_MIN( Group.CLAM, 0, 12, 1, 2, 3, 4, Unit.PLAIN ),
	CLAM_DMG_MAX( Group.CLAM, 1, 20, 1, 4, 6, 8, Unit.PLAIN ),
	CLAM_EXP( Group.CLAM, 1, 15, 1, 6, 6, 6, Unit.PLAIN ),
	CLAM_MAX_LVL( Group.CLAM, 1, 30, 1, 14, 14, 14, Unit.PLAIN ),
	CLAM_DR_MIN( Group.CLAM, 0, 6, 1, 0, 0, 1, Unit.PLAIN ),
	CLAM_DR_MAX( Group.CLAM, 0, 8, 1, 1, 2, 3, Unit.PLAIN ),
	CLAM_OPEN_STAGE( Group.CLAM, 1, 3, 1, 2, 2, 1, Unit.PLAIN ),
	CLAM_RELOAD( Group.CLAM, 1, 5, 1, 3, 2, 2, Unit.PLAIN ),
	CLAM_GOLD_MIN( Group.CLAM, 5, 100, 5, 40, 30, 20, Unit.PLAIN ),
	CLAM_GOLD_MAX( Group.CLAM, 5, 150, 5, 80, 60, 40, Unit.PLAIN ),

	//Silt shepherd
	SHEPHERD_HP( Group.SHEPHERD, 6, 62, 4, 18, 26, 34, Unit.PLAIN ),
	SHEPHERD_DEF( Group.SHEPHERD, 0, 20, 1, 5, 7, 9, Unit.PLAIN ),
	SHEPHERD_ATK( Group.SHEPHERD, 4, 30, 2, 8, 10, 12, Unit.PLAIN ),
	SHEPHERD_DMG_MIN( Group.SHEPHERD, 0, 8, 1, 1, 1, 2, Unit.PLAIN ),
	SHEPHERD_DMG_MAX( Group.SHEPHERD, 1, 12, 1, 2, 3, 4, Unit.PLAIN ),
	SHEPHERD_EXP( Group.SHEPHERD, 1, 15, 1, 6, 6, 6, Unit.PLAIN ),
	SHEPHERD_MAX_LVL( Group.SHEPHERD, 1, 30, 1, 13, 13, 13, Unit.PLAIN ),
	SHEPHERD_COOLDOWN( Group.SHEPHERD, 2, 20, 2, 14, 10, 6, Unit.PLAIN ),
	SHEPHERD_FIRST_CALL( Group.SHEPHERD, 0, 10, 1, 4, 2, 1, Unit.PLAIN ),
	SHEPHERD_RANGE( Group.SHEPHERD, 1, 12, 1, 5, 7, 8, Unit.PLAIN ),
	SHEPHERD_RADIUS( Group.SHEPHERD, 1, 4, 1, 1, 2, 2, Unit.PLAIN ),
	SHEPHERD_KEEP_DISTANCE( Group.SHEPHERD, 0, 6, 1, 3, 3, 3, Unit.PLAIN ),
	SHEPHERD_LOOT( Group.SHEPHERD, 0, 100, 5, 30, 20, 10, Unit.PERCENT );

	public enum Group { ENEMIES, ITEMS, REVIVE, TEAM, TIDE, CRAB, JELLY, CLAM, SHEPHERD }
	public enum Unit { PLAIN, PERCENT, TIMES }

	public enum Difficulty { EASY, MEDIUM, HARD }

	public final Group group;
	public final int min, max, step;
	public final Unit unit;
	private final int[] presets;

	//the value of the running game
	private int value;

	BalanceParam( Group group, int min, int max, int step, int easy, int medium, int hard, Unit unit ){
		this.group = group;
		this.min = min;
		this.max = max;
		this.step = step;
		this.unit = unit;
		presets = new int[]{ easy, medium, hard };
		value = medium;
	}

	public int get(){
		return value;
	}

	//a percent value as a factor
	public float factor(){
		return value / 100f;
	}

	public int preset( Difficulty difficulty ){
		return presets[difficulty.ordinal()];
	}

	public String key(){
		return name().toLowerCase( Locale.ENGLISH );
	}

	private String settingKey(){
		//the revive rule changed to 1 turn (2026-12): values chosen before are not used anymore
		if (this == REVIVE_TURNS) return "coop_bal_" + key() + "_v2";
		return "coop_bal_" + key();
	}

	//marks games saved with the revive rule of 1 turn / 10 % HP
	private static final String REVIVE_RULE = "coop_bal_revive_rule";

	//what is chosen for the next new game
	public int chosen(){
		return SPDSettings.getInt( settingKey(), preset( Difficulty.MEDIUM ), min, max );
	}

	public void choose( int chosen ){
		SPDSettings.put( settingKey(), chosen );
	}

	public static void choosePreset( Difficulty difficulty ){
		for (BalanceParam p : values()) p.choose( p.preset( difficulty ) );
	}

	public static void restoreLegacy( int strength, int count ){
		MOB_STRENGTH.value = Math.max( MOB_STRENGTH.min, Math.min( MOB_STRENGTH.max, strength ) );
		MOB_COUNT.value = Math.max( MOB_COUNT.min, Math.min( MOB_COUNT.max, count ) );
	}

	//easy and normal have the same values, only an easy game can be saved by hand
	private static final String SAVING = "coop_saving";
	private static boolean saving = false;

	public static boolean savingAllowed(){
		return saving;
	}

	//what players choose for the next new game
	public static void offer( boolean easy ){
		choosePreset( Difficulty.MEDIUM );
		SPDSettings.put( SAVING, easy );
	}

	//players only choose between easy and normal. Easy values chosen in an older version stay "easy",
	//other old values count as normal
	public static Difficulty offeredChoice(){
		Difficulty chosen = chosenPreset();
		if (chosen != Difficulty.MEDIUM) offer( chosen == Difficulty.EASY );
		return SPDSettings.getBoolean( SAVING, false ) ? Difficulty.EASY : Difficulty.MEDIUM;
	}

	//the difficulty the chosen values are exactly, or null for own values
	public static Difficulty chosenPreset(){
		for (Difficulty d : Difficulty.values()){
			boolean same = true;
			for (BalanceParam p : values()){
				if (p.chosen() != p.preset( d )){
					same = false;
					break;
				}
			}
			if (same) return d;
		}
		return null;
	}

	//the difficulty of the running game, or null for own values
	public static Difficulty currentPreset(){
		for (Difficulty d : Difficulty.values()){
			boolean same = true;
			for (BalanceParam p : values()){
				if (p.value != p.preset( d )){
					same = false;
					break;
				}
			}
			if (same) return d;
		}
		return null;
	}

	public static void useChosen(){
		for (BalanceParam p : values()) p.value = p.chosen();
		saving = SPDSettings.getBoolean( SAVING, false );
	}

	public static void useMedium(){
		for (BalanceParam p : values()) p.value = p.preset( Difficulty.MEDIUM );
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
			p.value = bundle.contains( key ) ? Math.max( p.min, Math.min( p.max, bundle.getInt( key ) ) ) : p.preset( Difficulty.MEDIUM );
		}
		//older games get the new revive rule
		if (!bundle.contains( REVIVE_RULE )){
			REVIVE_TURNS.value = REVIVE_TURNS.preset( Difficulty.MEDIUM );
		}
		//older easy games are known by their values, they keep these and can still be saved
		saving = bundle.contains( SAVING ) ? bundle.getBoolean( SAVING ) : currentPreset() == Difficulty.EASY;
	}
}
