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
package com.shatteredpixel.shatteredpixeldungeon.effects;

import com.badlogic.gdx.graphics.Pixmap;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.tiles.DungeonTilemap;
import com.watabou.gltextures.SmartTexture;
import com.watabou.glwrap.Texture;
import com.watabou.gltextures.TextureCache;
import com.watabou.noosa.Game;
import com.watabou.noosa.Image;
import com.watabou.utils.PointF;

/**
 * Coop: a pixel exclamation mark in the color of the player who pointed at a cell (NetChat.sendPing).
 * It drops onto the cell and bobs there until NetChat removes it. Drawn above the fog of war, so it
 * can also point into unexplored parts of the level.
 */
public class PingMark extends Image {

	//O outline, H highlight, C player color, D shade
	private static final String[] SHAPE = {
			".OOO.",
			"OHCDO",
			"OHCDO",
			"OHCDO",
			"OHCDO",
			"OHCDO",
			".OCO.",
			"..O..",
			".....",
			".OOO.",
			"OHCDO",
			"OCDDO",
			".OOO."
	};

	private static final float DROP = 0.2f;
	private static final float DROP_HEIGHT = 10f;

	public final int cell;
	private final float baseY;
	private float time;

	public PingMark( int cell, int color ){
		super( texture( color ) );
		this.cell = cell;

		PointF p = DungeonTilemap.tileCenterToWorld( cell );
		x = Math.round( p.x - width / 2f );
		//stands on the lower part of the cell, like a character would
		baseY = Math.round( p.y + DungeonTilemap.SIZE / 2f - 2 - height );
		y = baseY - DROP_HEIGHT;
		alpha( 0 );
	}

	@Override
	public void update() {
		super.update();
		time += Game.elapsed;

		if (time < DROP){
			float t = time / DROP;
			y = Math.round( baseY - DROP_HEIGHT * (1 - t * t) );
			alpha( t );
		} else {
			//a 1 pixel hop every half second, in steps like the game's own idle animations
			y = baseY - ((int)((time - DROP) * 2) % 2 == 1 ? 1 : 0);
			alpha( 1 );
		}
	}

	public static PingMark show( int cell, int color ){
		PingMark mark = new PingMark( cell, color );
		GameScene.effectOverFog( mark );
		return mark;
	}

	//the mark in a player's color, also the icon of the button which jumps to it
	public static SmartTexture texture( int color ){
		color &= 0xFFFFFF;
		return pixelArt( "coop_ping_" + Integer.toHexString( color ), SHAPE, "OHCD", new int[]{
				mix( color, 0x000000, 0.75f ),
				mix( color, 0xFFFFFF, 0.45f ),
				color,
				mix( color, 0x000000, 0.3f )} );
	}

	/**
	 * A small texture drawn from text rows: each char of chars stands for the RGB color at the same
	 * index of colors, any other char is transparent. Cached under key, so it also survives a lost
	 * graphics context.
	 */
	public static SmartTexture pixelArt( String key, String[] shape, String chars, int[] colors ){
		boolean drawn = TextureCache.contains( key );
		SmartTexture tx = TextureCache.create( key, shape[0].length(), shape.length );
		if (!drawn){
			Pixmap pm = tx.bitmap;
			pm.setBlending( Pixmap.Blending.None );
			for (int y = 0; y < shape.length; y++){
				for (int x = 0; x < shape[y].length(); x++){
					int i = chars.indexOf( shape[y].charAt( x ) );
					int argb = i < 0 ? 0 : 0xFF000000 | colors[i];
					//libGdx wants RGBA
					pm.drawPixel( x, y, (argb << 8) | (argb >>> 24) );
				}
			}
			tx.filter( Texture.NEAREST, Texture.NEAREST );
		}
		return tx;
	}

	public static int mix( int c1, int c2, float amount ){
		int r = Math.round( ((c1 >> 16) & 0xFF) * (1 - amount) + ((c2 >> 16) & 0xFF) * amount );
		int g = Math.round( ((c1 >> 8) & 0xFF) * (1 - amount) + ((c2 >> 8) & 0xFF) * amount );
		int b = Math.round( (c1 & 0xFF) * (1 - amount) + (c2 & 0xFF) * amount );
		return (r << 16) | (g << 8) | b;
	}
}
