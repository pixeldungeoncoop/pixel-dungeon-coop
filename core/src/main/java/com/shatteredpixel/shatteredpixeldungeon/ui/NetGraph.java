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
import com.shatteredpixel.shatteredpixeldungeon.coop.net.Net;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetClient;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetLink;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetSession;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.watabou.noosa.BitmapText;
import com.watabou.noosa.ColorBlock;
import com.watabou.noosa.Game;
import com.watabou.noosa.ui.Component;

/**
 * A small graph of the response times in an online game (bottom left), to tell whether a slow game
 * is the network's fault. Bars: round trip time of packets, every bar is half a second.
 * White dots (client): how long the host took to answer an own turn, network and host together.
 */
public class NetGraph extends Component {

	public static final int WIDTH  = 40;
	public static final int HEIGHT = 18;

	private static final int BARS = WIDTH - 2;
	private static final float STEP = 0.5f;
	//a bar of full height
	private static final int MAX_MS = 1000;
	private static final int GRAPH_H = HEIGHT - 7;

	private ColorBlock bg;
	private ColorBlock[] bars;
	private ColorBlock[] dots;
	private BitmapText label;

	//newest value last, -1: nothing measured. Made in createChildren(), which runs before field initializers.
	private int[] rtts;
	private int[] turns;
	private float sinceStep;
	private int lastShown = -1;

	@Override
	protected void createChildren() {
		bg = new ColorBlock(WIDTH, HEIGHT, 0xAA303030);
		add(bg);
		bars = new ColorBlock[BARS];
		dots = new ColorBlock[BARS];
		rtts = new int[BARS];
		turns = new int[BARS];
		for (int i = 0; i < BARS; i++){
			bars[i] = new ColorBlock(1, 0, 0xFFFFFFFF);
			add(bars[i]);
			dots[i] = new ColorBlock(1, 1, 0xFFFFFFFF);
			dots[i].visible = false;
			add(dots[i]);
			rtts[i] = turns[i] = -1;
		}
		label = new BitmapText(PixelScene.pixelFont);
		add(label);
	}

	@Override
	protected void layout() {
		bg.x = x;
		bg.y = y;
		label.x = x + 1;
		label.y = y;
		PixelScene.align(label);
		redraw();
	}

	@Override
	public void update() {
		NetLink link = NetSession.link();
		visible = Net.isOnline() && link != null && SPDSettings.coopNetGraph();
		if (!visible){
			//old values must not show up when the graph is switched on again
			if (link != null) link.takeRtts();
			if (Net.isClient()) NetClient.takeTurnTimes();
			return;
		}
		super.update();

		sinceStep += Game.elapsed;
		if (sinceStep < STEP) return;
		sinceStep = 0;

		System.arraycopy(rtts, 1, rtts, 0, BARS - 1);
		System.arraycopy(turns, 1, turns, 0, BARS - 1);
		rtts[BARS - 1] = max(link.takeRtts());
		turns[BARS - 1] = Net.isClient() ? max(NetClient.takeTurnTimes()) : -1;

		int shown = rtts[BARS - 1] >= 0 ? rtts[BARS - 1] : link.rtt();
		if (shown != lastShown){
			lastShown = shown;
			label.text(shown + " ms" + (link.viaRelay() ? " R" : ""));
			label.measure();
		}
		redraw();
	}

	private static int max( int[] values ){
		int m = -1;
		for (int v : values) m = Math.max(m, v);
		return m;
	}

	//square root scale: small times still show, 1 s and more fills the graph
	private static int heightOf( int ms ){
		return Math.max(1, Math.round(GRAPH_H * (float) Math.sqrt(Math.min(ms, MAX_MS) / (float) MAX_MS)));
	}

	private void redraw(){
		if (bars == null) return;
		float bottom = y + HEIGHT - 1;
		for (int i = 0; i < BARS; i++){
			ColorBlock b = bars[i];
			b.x = x + 1 + i;
			if (rtts[i] < 0){
				//no answer in this half second, only keepalives that were not answered (yet)
				b.size(1, 1);
				b.y = bottom - 1;
				b.hardlight(0x555555);
			} else {
				int h = heightOf(rtts[i]);
				b.size(1, h);
				b.y = bottom - h;
				b.hardlight(rtts[i] < 150 ? 0x44DD44 : rtts[i] < 400 ? 0xEECC33 : 0xEE4444);
			}
			ColorBlock d = dots[i];
			d.visible = turns[i] >= 0;
			if (d.visible){
				d.x = b.x;
				d.y = bottom - heightOf(turns[i]) - 1;
			}
		}
	}
}
