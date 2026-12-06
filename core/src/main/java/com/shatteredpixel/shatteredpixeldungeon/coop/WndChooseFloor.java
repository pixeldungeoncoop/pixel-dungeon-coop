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

package com.shatteredpixel.shatteredpixeldungeon.coop;

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Amulet;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.shatteredpixel.shatteredpixeldungeon.ui.RedButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.windows.IconTitle;

/**
 * Stairs up lead to any floor above, not only to the previous one (E77). One button per floor,
 * the window works the same on the client, it only consists of buttons.
 */
public class WndChooseFloor extends Window {

	private static final int WIDTH_P = 120;
	private static final int WIDTH_L = 144;

	private static final int MARGIN     = 2;
	private static final int BTN_HEIGHT = 18;
	private static final int PER_ROW    = 5;

	//only on the main path, and not while the amulet is carried up: that ascent goes floor by floor
	public static boolean offered( LevelTransition transition ){
		return transition.type == LevelTransition.Type.REGULAR_ENTRANCE
				&& Dungeon.branch == 0 && transition.destBranch == 0
				&& transition.destDepth >= 2
				&& !Party.anyHero(h -> h.belongings.getItem(Amulet.class) != null);
	}

	public WndChooseFloor( Hero hero, LevelTransition transition ){
		super();

		int width = PixelScene.landscape() ? WIDTH_L : WIDTH_P;

		IconTitle title = new IconTitle(Icons.get(Icons.STAIRS), Messages.get(this, "title"));
		title.setRect(0, 0, width, 0);
		add(title);
		float pos = title.bottom() + 2*MARGIN;

		RenderedTextBlock message = PixelScene.renderTextBlock(6);
		message.text(Messages.get(this, "message"), width);
		message.setPos(0, pos);
		add(message);
		pos = message.bottom() + 2*MARGIN;

		//the deepest floor first, it's the usual choice
		float btnWidth = (width - (PER_ROW - 1) * MARGIN) / (float) PER_ROW;
		int last = transition.destDepth;
		for (int i = 0; i < last; i++){
			final int depth = last - i;
			RedButton btn = new RedButton(Integer.toString(depth)){
				@Override
				protected void onClick() {
					hide();
					LevelTransition chosen = depth == transition.destDepth ? transition
							: new LevelTransition(Dungeon.level, transition.cell(), LevelTransition.Type.REGULAR_ENTRANCE,
									depth, 0, LevelTransition.Type.REGULAR_EXIT);
					Party.transitionLeader = hero;
					Dungeon.level.goThrough(hero, chosen);
				}
			};
			if (depth == last) btn.textColor(TITLE_COLOR);
			int col = i % PER_ROW;
			btn.setRect(col * (btnWidth + MARGIN), pos, btnWidth, BTN_HEIGHT);
			add(btn);
			if (col == PER_ROW - 1 || i == last - 1) pos += BTN_HEIGHT + MARGIN;
		}

		resize(width, (int)(pos - MARGIN));
	}
}
