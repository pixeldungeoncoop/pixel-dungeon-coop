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

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.coop.CoopOverlay;
import com.shatteredpixel.shatteredpixeldungeon.coop.CoopUI;
import com.shatteredpixel.shatteredpixeldungeon.coop.Party;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.Net;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetClient;
import com.watabou.noosa.Image;

/**
 * Coop: a pointer around the own avatar (like the compass to the exit) in the partner's colour.
 * One points to the partner, a fainter one to the goal of the partner's current action, if any.
 */
public class PartnerCompass extends Image {

	private static final float RAD_2_G = 180f / 3.1415926f;
	private static final float RADIUS  = 12;

	private final boolean toGoal;

	public PartnerCompass( boolean toGoal ) {
		super();
		copy( Icons.COMPASS.get() );
		origin.set( width / 2, RADIUS );
		this.toGoal = toGoal;
		visible = false;
	}

	@Override
	public void update() {
		super.update();

		Hero me = Party.viewer();
		Hero partner = me != null ? Party.partnerOf( me ) : null;
		int cell = partner == null || !partner.isAlive() ? -1 : toGoal ? goalOf( partner ) : partner.pos;
		if (cell < 0 || Dungeon.level == null || cell >= Dungeon.level.length() || cell == me.pos){
			visible = false;
			return;
		}
		visible = true;

		int w = Dungeon.level.width();
		float dx = cell % w - me.pos % w;
		float dy = cell / w - me.pos / w;
		//0 degrees points up, like the compass
		angle = (float) Math.atan2( dx, -dy ) * RAD_2_G;
		hardlight( CoopUI.color( partner ) );
		alpha( toGoal ? 0.5f : 1f );
	}

	//the goal of the partner's current action, -1 if there is none
	private static int goalOf( Hero partner ){
		int[] plans = Net.isClient() ? NetClient.plans() : CoopOverlay.plans();
		int i = Party.indexOf( partner );
		if (plans == null || 2*i+1 >= plans.length || plans[2*i] == CoopOverlay.PLAN_NONE) return -1;
		int goal = plans[2*i+1];
		return goal == partner.pos ? -1 : goal;
	}
}
