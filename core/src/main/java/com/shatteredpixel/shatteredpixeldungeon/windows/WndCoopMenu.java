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

import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.TitleScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;

/**
 * Entry point for all games from the title screen ("Betritt das Dungeon"): hosting or joining an online
 * game, the relay brokers of online games and the save transfer. The fork is online coop only: there is no
 * solo play and no play of both heroes on one device.
 */
public class WndCoopMenu extends WndOptions {

	public WndCoopMenu(){
		super( Icons.get( Icons.TALENT ),
				Messages.get( WndCoopMenu.class, "title" ),
				Messages.get( WndCoopMenu.class, "message" ),
				Messages.get( WndCoopMenu.class, "host" ),
				Messages.get( WndCoopMenu.class, "join" ),
				Messages.get( WndCoopMenu.class, "brokers" ),
				Messages.get( WndCoopMenu.class, "saves" ) );
	}

	@Override
	protected void onSelect( int index ) {
		if (index == 0){
			ShatteredPixelDungeon.scene().addToFront( new WndNetHost() );
		} else if (index == 1){
			WndNetJoin.ask();
		} else if (index == 2){
			ShatteredPixelDungeon.scene().addToFront( new WndCoopBrokers() );
		} else if (index == 3){
			ShatteredPixelDungeon.scene().addToFront( new WndSaveTransfer() );
		}
	}
}
