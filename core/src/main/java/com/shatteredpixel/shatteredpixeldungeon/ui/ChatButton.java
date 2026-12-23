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
import com.shatteredpixel.shatteredpixeldungeon.coop.net.Net;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetHost;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetChat;
import com.shatteredpixel.shatteredpixeldungeon.effects.PingMark;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndTextInput;
import com.watabou.noosa.Image;

/**
 * Online coop: opens a single line to write to the partner, above the graph of response times.
 */
public class ChatButton extends StyledButton {

	public static final int WIDTH  = 17;
	public static final int HEIGHT = 15;

	//O outline, W bubble, S shade of the bubble
	private static final String[] BUBBLE = {
			".OOOOOOOOO.",
			"OWWWWWWWWWO",
			"OWOWWOWWOWO",
			"OWWWWWWWWSO",
			".OWOOOOOOO.",
			".OO........"
	};

	public ChatButton() {
		super( Chrome.Type.GREY_BUTTON_TR, "" );
		icon( new Image( PingMark.pixelArt( "coop_chat", BUBBLE, "OWS",
				new int[]{ 0x2A2A2A, 0xF0F0F0, 0xB8B8B8 } ) ) );
		setSize( WIDTH, HEIGHT );
	}

	@Override
	protected void onClick() {
		GameScene.showLocal( new WndTextInput( null, null, "", 120, false,
				Messages.get( this, "send" ), Messages.get( this, "cancel" ), false ){
			@Override
			public void onSelect( boolean positive, String text ) {
				if (positive) NetChat.sendChat( text );
			}
		} );
	}

	@Override
	protected String hoverText() {
		return Messages.get( this, "hover" );
	}

	@Override
	public void update() {
		//(the bot talks, but doesn't understand anything)
		visible = Net.isOnline() && !NetHost.bot;
		super.update();
	}
}
