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

import com.watabou.noosa.Game;
import com.shatteredpixel.shatteredpixeldungeon.GamesInProgress;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.Net;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetHost;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.HeroSelectScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.StartScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;

/**
 * Entry point for all games from the title screen ("Betritt das Dungeon"): hosting or joining an online
 * game, or a game with the bot as player 2. There is no solo play and no play of both heroes on one device.
 */
public class WndCoopMenu extends WndOptions {

	public WndCoopMenu(){
		super( Icons.get( Icons.TALENT ),
				Messages.get( WndCoopMenu.class, "title" ),
				Messages.get( WndCoopMenu.class, "message" ),
				Messages.get( WndCoopMenu.class, "host" ),
				Messages.get( WndCoopMenu.class, "join" ),
				Messages.get( WndCoopMenu.class, "bot" ) );
		Game.platform.requestLocalNetworkAccess();
	}

	@Override
	protected void onSelect( int index ) {
		if (index == 0){
			ShatteredPixelDungeon.scene().addToFront( new WndNetHost() );
		} else if (index == 1){
			WndNetJoin.ask();
		} else if (index == 2){
			playWithBot();
		}
	}

	//a new game with the bot, or a saved one if there is any (every coop run can be continued with the bot)
	private static void playWithBot(){
		boolean saved = false;
		for (GamesInProgress.Info g : GamesInProgress.checkAll()) if (g.coopClass != null) saved = true;
		if (!saved){
			newGame();
			return;
		}
		ShatteredPixelDungeon.scene().addToFront( new WndOptions( Icons.get( Icons.TALENT ),
				Messages.get( WndCoopMenu.class, "bot" ),
				Messages.get( WndCoopMenu.class, "bot_info" ),
				Messages.get( WndNetHost.class, "new_game" ),
				Messages.get( WndNetHost.class, "continue" ) ){
			@Override
			protected void onSelect( int index ) {
				if (index == 0){
					newGame();
				} else if (index == 1){
					NetHost.startBot();
					ShatteredPixelDungeon.switchScene( StartScene.class );
				}
			}
		} );
	}

	private static void newGame(){
		WndSaveSlot.confirmNewGame( () -> {
			//a lobby which is still open would send the bot's game to player 2
			if (Net.isOnline()) Net.stopAll();
			GamesInProgress.curSlot = GamesInProgress.AUTO_SLOT;
			HeroSelectScene.startBotSetup();
			ShatteredPixelDungeon.switchScene( HeroSelectScene.class );
		} );
	}
}
