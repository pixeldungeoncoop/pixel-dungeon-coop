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

import com.watabou.noosa.ColorBlock;
import com.watabou.noosa.Game;
import com.watabou.noosa.ui.Component;

/**
 * Coop: a transparent pause sign which lights up and fades in the middle of the screen when the
 * partner's turn cut off this player's walk or action (CoopRules.inputExpired).
 */
public class PauseFlash extends Component {

	private static final float BAR_W = 7;
	private static final float BAR_H = 24;
	private static final float GAP = 6;

	private static final float RISE = 0.15f;
	private static final float FADE = 0.9f;
	private static final float MAX_ALPHA = 0.55f;

	private ColorBlock left, right;
	private float time;

	@Override
	protected void createChildren() {
		left = new ColorBlock(BAR_W, BAR_H, 0xFFFFFFFF);
		right = new ColorBlock(BAR_W, BAR_H, 0xFFFFFFFF);
		add(left);
		add(right);
		width = 2 * BAR_W + GAP;
		height = BAR_H;
		alpha(0);
	}

	@Override
	protected void layout() {
		left.x = x;
		left.y = y;
		right.x = x + BAR_W + GAP;
		right.y = y;
	}

	private void alpha( float a ){
		left.alpha(a);
		right.alpha(a);
	}

	@Override
	public void update() {
		super.update();
		time += Game.elapsed;
		if (time < RISE){
			alpha(MAX_ALPHA * time / RISE);
		} else if (time < RISE + FADE){
			alpha(MAX_ALPHA * (1 - (time - RISE) / FADE));
		} else {
			killAndErase();
		}
	}
}
