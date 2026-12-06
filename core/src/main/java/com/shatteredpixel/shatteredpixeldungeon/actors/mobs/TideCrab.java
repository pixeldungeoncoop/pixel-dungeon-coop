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
package com.shatteredpixel.shatteredpixeldungeon.actors.mobs;

import com.shatteredpixel.shatteredpixeldungeon.coop.BalanceParam;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.items.food.MysteryMeat;
import com.shatteredpixel.shatteredpixeldungeon.sprites.TideCrabSprite;

//fast and armored in the water, a slow and easy target on dry ground
public class TideCrab extends Mob {

	{
		spriteClass = TideCrabSprite.class;

		HP = HT = BalanceParam.CRAB_HP.get();
		defenseSkill = BalanceParam.CRAB_DEF.get();

		EXP = BalanceParam.CRAB_EXP.get();
		maxLvl = BalanceParam.CRAB_MAX_LVL.get();

		loot = MysteryMeat.class;
		lootChance = BalanceParam.CRAB_LOOT.factor();
	}

	private boolean inWater(){
		return Dungeon.level != null && Dungeon.level.water[pos];
	}

	@Override
	public float speed() {
		return super.speed() * (inWater() ? BalanceParam.CRAB_SPEED_WATER : BalanceParam.CRAB_SPEED_LAND).factor();
	}

	@Override
	public int damageRoll() {
		return BalanceParam.roll( BalanceParam.CRAB_DMG_MIN, BalanceParam.CRAB_DMG_MAX );
	}

	@Override
	public int attackSkill( Char target ) {
		return BalanceParam.CRAB_ATK.get();
	}

	@Override
	public int drRoll() {
		return super.drRoll() + (inWater() ? BalanceParam.roll( BalanceParam.CRAB_DR_WATER_MIN, BalanceParam.CRAB_DR_WATER_MAX )
				: BalanceParam.roll( BalanceParam.CRAB_DR_LAND_MIN, BalanceParam.CRAB_DR_LAND_MAX ));
	}
}
