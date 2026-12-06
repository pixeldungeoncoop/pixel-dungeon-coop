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

import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator;

/**
 * Coop: a hero with this buff has fallen and waits to be revived by their partner.
 * Downed heroes have 0 HP, cannot act, are invulnerable and are ignored by enemies.
 */
public class Downed extends Buff {

	{
		type = buffType.NEUTRAL;
		announced = true;
		revivePersists = false;
	}

	@Override
	public boolean attachTo( Char target ) {
		if (!(target instanceof Hero)) return false;
		if (super.attachTo( target )){
			((Hero) target).setDowned( true );
			//being downed clears all harmful effects
			for (Buff b : target.buffs()){
				if (b != this && b.type == buffType.NEGATIVE){
					b.detach();
				}
			}
			return true;
		}
		return false;
	}

	@Override
	public void detach() {
		if (target instanceof Hero) ((Hero) target).setDowned( false );
		super.detach();
	}

	@Override
	public boolean act() {
		//downed heroes don't bleed out (E24)
		spend( TICK );
		return true;
	}

	@Override
	public int icon() {
		return BuffIndicator.ANKH;
	}

	@Override
	public void tintIcon( com.watabou.noosa.Image icon ) {
		icon.hardlight( 0.6f, 0.6f, 0.6f );
	}

	@Override
	public String desc() {
		return Messages.get( this, "desc" );
	}
}
