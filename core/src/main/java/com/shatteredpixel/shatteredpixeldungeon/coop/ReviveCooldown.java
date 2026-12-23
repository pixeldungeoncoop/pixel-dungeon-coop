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

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.FlavourBuff;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator;

/**
 * Coop: a hero who was revived can't be revived again for a while. If they fall before that, their partner has to
 * hold out alone until it is over.
 */
public class ReviveCooldown extends FlavourBuff {

	{
		//(falling removes negative buffs, this one has to stay)
		type = buffType.NEUTRAL;
	}

	//how many turns the hero can't be revived yet, 0 if they can
	public static int turns( Hero hero ){
		ReviveCooldown c = hero.buff( ReviveCooldown.class );
		return c == null ? 0 : (int) Math.ceil( Math.max( 0, c.cooldown() ) );
	}

	@Override
	public int icon() {
		return BuffIndicator.ANKH;
	}

	@Override
	public void tintIcon( com.watabou.noosa.Image icon ) {
		icon.hardlight( 1f, 0.4f, 0.4f );
	}

	@Override
	public float iconFadePercent() {
		float all = Math.max( 1, BalanceParam.REVIVE_COOLDOWN.get() );
		return Math.max( 0, (all - visualcooldown()) / all );
	}
}
