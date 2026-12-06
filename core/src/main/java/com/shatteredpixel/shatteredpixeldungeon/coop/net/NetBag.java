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
package com.shatteredpixel.shatteredpixeldungeon.coop.net;

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.coop.Party;
import com.shatteredpixel.shatteredpixeldungeon.effects.EmoIcon;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndQuickBag;
import com.watabou.utils.Bundle;
import com.watabou.utils.PointF;

/**
 * Online coop: a small backpack above the partner's hero while they have their backpack open, so the
 * other player knows why nothing happens. Each device tells the other when its backpack opens or closes.
 */
public class NetBag {

	private static boolean sentOpen;
	private static volatile boolean partnerOpen;
	private static BagIcon icon;

	//render thread, every frame of the game scene
	public static void update(){
		if (!Net.isOnline()){
			partnerOpen = sentOpen = false;
			return;
		}

		boolean open = GameScene.showingWindow( WndBag.class ) || GameScene.showingWindow( WndQuickBag.class );
		if (open != sentOpen){
			sentOpen = open;
			Bundle b = NetSession.message( "bag" );
			b.put( "open", open );
			NetSession.send( b );
		}

		Hero partner = Party.get( 1 - Net.localHeroIndex );
		CharSprite sprite = partner != null && partner.isAlive() ? partner.sprite : null;
		boolean show = partnerOpen && sprite != null && sprite.visible;
		if (icon != null && (!show || icon.parent == null || icon.owner() != sprite)){
			icon.killAndErase();
			icon = null;
		}
		if (show && icon == null){
			icon = new BagIcon( sprite );
		}
	}

	public static boolean partnerOpen(){
		return partnerOpen;
	}

	//the partner's backpack opened or closed
	public static void received( Bundle m ){
		partnerOpen = m.getBoolean( "open" );
	}

	//a new connection: the partner tells again once their backpack opens
	public static void reset(){
		partnerOpen = sentOpen = false;
	}

	private static class BagIcon extends EmoIcon {

		BagIcon( CharSprite owner ){
			super( owner );
			copy( Icons.get( Icons.BACKPACK ) );
			maxSize = 1.15f;
			timeScale = 0.6f;
			x = owner.x + owner.width - width / 2;
			y = owner.y - height;
		}

		CharSprite owner(){
			return owner;
		}

		@Override
		protected PointF centerPoint(){
			//like the other icons above characters: up and left, centered at the bottom-left
			return new PointF( 2.5f + 0.25f*width(), 2.5f + 0.75f*height() );
		}
	}
}
