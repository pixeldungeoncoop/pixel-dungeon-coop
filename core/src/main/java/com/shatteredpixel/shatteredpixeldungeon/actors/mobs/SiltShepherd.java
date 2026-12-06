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
import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.levels.TideLevel;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.sprites.SiltShepherdSprite;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.watabou.noosa.audio.Sample;
import com.watabou.utils.Bundle;

//hardly fights itself and keeps its distance, but calls the water to the heroes' feet whatever the
//tide. That makes crabs fast, opens the way for the shock of the jellies. The one to reach first.
public class SiltShepherd extends Mob {

	{
		spriteClass = SiltShepherdSprite.class;

		HP = HT = BalanceParam.SHEPHERD_HP.get();
		defenseSkill = BalanceParam.SHEPHERD_DEF.get();

		EXP = BalanceParam.SHEPHERD_EXP.get();
		maxLvl = BalanceParam.SHEPHERD_MAX_LVL.get();

		loot = Generator.Category.POTION;
		lootChance = BalanceParam.SHEPHERD_LOOT.factor();
	}

	private int cooldown = BalanceParam.SHEPHERD_FIRST_CALL.get();

	@Override
	protected boolean act() {
		if (cooldown > 0) cooldown--;
		if (cooldown == 0 && state == HUNTING && enemy != null && enemy.isAlive()
				&& Dungeon.level instanceof TideLevel && !Dungeon.level.water[enemy.pos]
				&& Dungeon.level.distance( pos, enemy.pos ) <= BalanceParam.SHEPHERD_RANGE.get()
				&& new Ballistica( pos, enemy.pos, Ballistica.MAGIC_BOLT ).collisionPos == enemy.pos){
			cooldown = BalanceParam.SHEPHERD_COOLDOWN.get();
			((TideLevel) Dungeon.level).callWater( enemy.pos, BalanceParam.SHEPHERD_RADIUS.get() );
			if (sprite != null && sprite.visible){
				sprite.zap( enemy.pos );
				Sample.INSTANCE.play( Assets.Sounds.WATER );
				GLog.w( Messages.get( this, "calls_water" ) );
			}
			spend( TICK );
			return true;
		}
		return super.act();
	}

	@Override
	protected boolean getCloser( int target ) {
		if (state == HUNTING && enemy != null && Dungeon.level.distance( pos, enemy.pos ) <= BalanceParam.SHEPHERD_KEEP_DISTANCE.get()){
			return false;
		}
		return super.getCloser( target );
	}

	@Override
	public int damageRoll() {
		return BalanceParam.roll( BalanceParam.SHEPHERD_DMG_MIN, BalanceParam.SHEPHERD_DMG_MAX );
	}

	@Override
	public int attackSkill( Char target ) {
		return BalanceParam.SHEPHERD_ATK.get();
	}

	private static final String COOLDOWN = "cooldown";

	@Override
	public void storeInBundle( Bundle bundle ) {
		super.storeInBundle( bundle );
		bundle.put( COOLDOWN, cooldown );
	}

	@Override
	public void restoreFromBundle( Bundle bundle ) {
		super.restoreFromBundle( bundle );
		cooldown = bundle.getInt( COOLDOWN );
	}
}
