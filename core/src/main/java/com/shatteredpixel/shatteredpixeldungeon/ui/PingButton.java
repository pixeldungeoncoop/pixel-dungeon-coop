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
package com.shatteredpixel.shatteredpixeldungeon.ui;

import com.shatteredpixel.shatteredpixeldungeon.Chrome;
import com.shatteredpixel.shatteredpixeldungeon.coop.CoopUI;
import com.shatteredpixel.shatteredpixeldungeon.coop.Party;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.Net;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetChat;
import com.shatteredpixel.shatteredpixeldungeon.effects.PingMark;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.CellSelector;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndGame;
import com.watabou.noosa.Image;

/**
 * Online coop: points at a cell for the partner (NetChat.sendPing), above the chat button.
 */
public class PingButton extends StyledButton {

	private int shownColor = -1;

	public PingButton() {
		super( Chrome.Type.GREY_BUTTON_TR, "" );
		setSize( ChatButton.WIDTH, ChatButton.HEIGHT );
	}

	@Override
	protected void onClick() {
		choose();
	}

	//lets the player pick the cell, also from the game menu
	public static void choose(){
		class PingListener extends CellSelector.Listener implements CellSelector.AnytimeListener {
			@Override
			public void onSelect( Integer cell ) {
				if (cell != null) NetChat.sendPing( cell );
			}

			@Override
			public String prompt() {
				return Messages.get( WndGame.class, "ping_prompt" );
			}
		}
		GameScene.selectCellLocal( new PingListener() );
	}

	@Override
	protected String hoverText() {
		return Messages.get( WndGame.class, "ping_prompt" );
	}

	@Override
	public void update() {
		visible = Net.isOnline() && Party.get( Net.localHeroIndex ) != null;
		if (visible){
			int color = CoopUI.color( Party.get( Net.localHeroIndex ) );
			if (color != shownColor){
				shownColor = color;
				icon( new Image( PingMark.texture( color ) ) );
			}
		}
		super.update();
	}
}
