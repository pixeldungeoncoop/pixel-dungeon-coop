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

import com.shatteredpixel.shatteredpixeldungeon.coop.CoopUI;
import com.shatteredpixel.shatteredpixeldungeon.coop.Party;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.Net;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetChat;
import com.shatteredpixel.shatteredpixeldungeon.effects.PingMark;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTilemap;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Image;

/**
 * Coop: shown at the bottom of the tags while the partner's ping mark is there (NetChat.pinged).
 * A tap moves the camera to the mark.
 */
public class PingIndicator extends Tag {

	private Image icon;
	private int shownCell = -1;

	public PingIndicator() {
		super( 0xA3A695 );
		setSize( SIZE, SIZE );
		visible = false;
	}

	@Override
	protected void createChildren() {
		super.createChildren();
		icon = new Image();
		add( icon );
	}

	@Override
	protected void layout() {
		super.layout();
		if (!flipped)   icon.x = x + (SIZE - icon.width()) / 2f + 1;
		else            icon.x = x + width - (SIZE + icon.width()) / 2f - 1;
		icon.y = y + (height - icon.height()) / 2f;
		PixelScene.align( icon );
	}

	@Override
	protected void onClick() {
		super.onClick();
		int cell = NetChat.partnerPing();
		if (cell >= 0){
			Camera.main.panTo( DungeonTilemap.tileCenterToWorld( cell ), 5f );
			Camera.main.userMoved = true;
		}
	}

	@Override
	protected String hoverText() {
		return Messages.get( this, "hover" );
	}

	@Override
	public void update() {
		int cell = Net.isOnline() ? NetChat.partnerPing() : -1;
		visible = cell >= 0;
		if (visible && cell != shownCell){
			int color = CoopUI.color( Party.get( 1 - Net.localHeroIndex ) );
			icon.texture( PingMark.texture( color ) );
			icon.scale.set( 1.5f );
			setColor( PingMark.mix( color, 0x808080, 0.5f ) );
			layout();
			flash();
		}
		shownCell = cell;
		super.update();
	}
}
