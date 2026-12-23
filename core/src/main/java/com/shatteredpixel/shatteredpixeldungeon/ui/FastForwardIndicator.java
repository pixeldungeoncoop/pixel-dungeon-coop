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

import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.coop.CoopInput;
import com.shatteredpixel.shatteredpixeldungeon.coop.CoopRules;
import com.shatteredpixel.shatteredpixeldungeon.coop.CoopUI;
import com.shatteredpixel.shatteredpixeldungeon.coop.Party;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.Net;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetClient;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetHost;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.watabou.noosa.Image;

/**
 * Coop: switches fast forward on and off, next to the resume button. With fast forward a long walk
 * goes on by itself after the partner's turn (CoopRules.inputExpired). Bright: on, dim: off.
 */
public class FastForwardIndicator extends Tag {

	//two arrows: the fast forward sign
	private Image arrow1, arrow2;

	private boolean shownOn;

	public FastForwardIndicator() {
		super( 0x6A8FB5 );
		setSize( SIZE, SIZE );
		visible = false;
	}

	@Override
	protected void createChildren() {
		super.createChildren();
		arrow1 = Icons.get( Icons.ARROW );
		arrow2 = Icons.get( Icons.ARROW );
		add( arrow1 );
		add( arrow2 );
	}

	@Override
	protected void layout() {
		super.layout();
		float cx = !flipped ? x + SIZE / 2f + 1 : x + width - SIZE / 2f - 1;
		arrow1.x = cx - arrow1.width() + 1;
		arrow2.x = cx - 1;
		arrow1.y = arrow2.y = y + (height - arrow1.height) / 2f;
		PixelScene.align( arrow1 );
		PixelScene.align( arrow2 );
	}

	@Override
	protected void onClick() {
		super.onClick();
		boolean on = !SPDSettings.coopFastForward();
		CoopRules.setFastForward( on );
		CoopUI.banner( Messages.get( this, on ? "on" : "off" ), CoopUI.color( Party.viewer() ), 1f );
		//a walk the partner's turn cut off goes on right away, otherwise on the hero's next turn (Hero.act)
		boolean resumable = Net.isClient() ? NetClient.canResume() : Party.local().lastAction != null;
		if (on && resumable && Party.local().ready) CoopInput.resume();
	}

	@Override
	protected String hoverText() {
		return Messages.get( this, "hover" );
	}

	@Override
	public void update() {
		visible = !NetHost.bot && Party.isCoop() && Party.viewer() != null && Party.viewer().isAlive();
		boolean on = SPDSettings.coopFastForward();
		if (on != shownOn || arrow1.alpha() == 1f && !on){
			shownOn = on;
			float a = on ? 1f : 0.35f;
			arrow1.alpha( a );
			arrow2.alpha( a );
			if (on) flash();
		}
		super.update();
	}
}
