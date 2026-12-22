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
package com.shatteredpixel.shatteredpixeldungeon.windows;

import com.shatteredpixel.shatteredpixeldungeon.coop.BalanceParam;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;

/**
 * The difficulty of a new coop game: easy, in which the game can be saved, or normal without saving.
 * The balance values behind them (BalanceParam) are not shown to players.
 */
public class WndCoopBalance extends WndOptions {

	public WndCoopBalance(){
		super( Icons.get( Icons.WARNING ),
				Messages.get( WndCoopBalance.class, "title" ),
				Messages.get( WndCoopBalance.class, "info" ),
				Messages.get( WndCoopBalance.class, "easy_option" ),
				Messages.get( WndCoopBalance.class, "normal_option" ) );
	}

	@Override
	protected void onSelect( int index ) {
		BalanceParam.choosePreset( index == 0 ? BalanceParam.Difficulty.EASY : BalanceParam.Difficulty.MEDIUM );
	}
}
