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

import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.Button;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.watabou.noosa.Visual;
import com.watabou.utils.Bundle;

/**
 * A copy of a window which is open on the host for this player (4.2).
 * It only draws what the host sends, clicks are sent back to the host.
 */
public class WndRemote extends Window {

	private final int id;
	private int buttonCount;

	public WndRemote( final int id, Bundle wnd ){
		super();
		this.id = id;

		//the host's frame is part of the received visuals
		chrome.visible = false;
		resize(wnd.getInt(WindowCodec.WIDTH), wnd.getInt(WindowCodec.HEIGHT));

		Bundle[] visuals = wnd.getBundleArray(WindowCodec.VISUALS);
		if (visuals != null) {
			for (Bundle v : visuals) {
				Visual vis = WindowCodec.decodeVisual(v, PixelScene.pixelFont);
				if (vis != null) add(vis);
			}
		}

		Bundle[] buttons = wnd.getBundleArray(WindowCodec.BUTTONS);
		if (buttons != null) {
			buttonCount = buttons.length;
			for (int i = 0; i < buttons.length; i++) {
				final int idx = i;
				Button b = new Button(){
					@Override
					protected void onClick() {
						NetClient.clickButton(id, idx);
					}
				};
				add(b);
				b.setRect(buttons[i].getFloat("x"), buttons[i].getFloat("y"),
						buttons[i].getFloat("w"), buttons[i].getFloat("h"));
			}
		}
	}

	@Override
	public void onBackPressed() {
		NetClient.backPressed(id);
	}

	//testing (coop autopilot): clicks a button like a player, false if there is no such button
	public boolean clickButton( int index ){
		if (index < 0 || index >= buttonCount) return false;
		NetClient.clickButton(id, index);
		return true;
	}
}
