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
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.watabou.noosa.Game;
import com.watabou.noosa.NinePatch;
import com.watabou.noosa.ui.Component;

/**
 * Short notice which fades out, e.g. "Player 2's turn" in hot-seat coop.
 */
public class TurnBanner extends Component {

	private static final float SHOW_TIME = 1.2f;
	private static final float FADE_TIME = 0.6f;

	private NinePatch bg;
	private RenderedTextBlock text;

	private float time = SHOW_TIME + FADE_TIME;

	public TurnBanner( String message, int color ){
		this( message, color, SHOW_TIME );
	}

	//e.g. longer for news like the partner joining
	public TurnBanner( String message, int color, float showTime ){
		super();
		time = showTime + FADE_TIME;
		text.text( message );
		text.hardlight( color );
		width = text.width() + bg.marginHor() + 8;
		height = text.height() + bg.marginVer() + 4;
	}

	@Override
	protected void createChildren() {
		super.createChildren();
		bg = Chrome.get( Chrome.Type.TOAST_TR );
		add( bg );
		text = PixelScene.renderTextBlock( 9 );
		add( text );
	}

	@Override
	protected void layout() {
		super.layout();
		bg.x = x;
		bg.y = y;
		bg.size( width, height );
		text.setPos( x + (width - text.width()) / 2f, y + (height - text.height()) / 2f );
		PixelScene.align( text );
	}

	@Override
	public void update() {
		super.update();
		time -= Game.elapsed;
		if (time <= 0){
			killAndErase();
		} else if (time < FADE_TIME){
			float a = time / FADE_TIME;
			bg.alpha( a );
			text.alpha( a );
		}
	}
}
