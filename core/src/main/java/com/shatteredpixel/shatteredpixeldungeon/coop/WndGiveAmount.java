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

import com.shatteredpixel.shatteredpixeldungeon.Chrome;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.PlayerPrompts;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.Waterskin;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.Button;
import com.shatteredpixel.shatteredpixeldungeon.ui.RedButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.windows.IconTitle;
import com.watabou.input.PointerEvent;
import com.watabou.noosa.ColorBlock;
import com.watabou.noosa.NinePatch;
import com.watabou.noosa.PointerArea;
import com.watabou.utils.GameMath;
import com.watabou.utils.PointF;

/**
 * Coop: how many items of a stack are handed to the partner, chosen with a slider (E41).
 * The copy of the window on the client only knows buttons, so for a remote player the slider track
 * is made of invisible buttons, one per section; a local player drags the knob.
 */
public class WndGiveAmount extends Window {

	private static final int WIDTH_P = 120;
	private static final int WIDTH_L = 144;

	private static final int MARGIN        = 2;
	private static final int BTN_HEIGHT    = 18;
	private static final int SLIDER_HEIGHT = 16;
	private static final int SECTIONS      = 20;

	private final Hero hero;
	private final Item item;
	private final int max;
	private int amount;

	private ColorBlock track;
	private NinePatch knob;
	private RenderedTextBlock amountTxt;

	public WndGiveAmount( Hero hero, Item item ){
		this( hero, item, item.quantity() );
	}

	//for a waterskin, the amount is the number of dew drops
	public WndGiveAmount( Hero hero, Item item, int max ){
		super();
		this.hero = hero;
		this.item = item;
		this.max = max;
		amount = Math.max(1, max / 2);

		int width = PixelScene.landscape() ? WIDTH_L : WIDTH_P;

		IconTitle title = new IconTitle(item);
		title.setRect(0, 0, width, 0);
		add(title);
		float pos = title.bottom() + 2*MARGIN;

		Hero partner = CoopItems.givingTarget(hero);
		RenderedTextBlock message = PixelScene.renderTextBlock(6);
		message.text(Messages.get(this, item instanceof Waterskin ? "dew_message" : "message",
				partner != null ? CoopUI.name(partner) : "-"), width);
		message.setPos(0, pos);
		add(message);
		pos = message.bottom() + 2*MARGIN;

		//the slider: background, track, knob
		NinePatch bg = Chrome.get(Chrome.Type.RED_BUTTON);
		bg.alpha(0.5f);
		bg.size(width, SLIDER_HEIGHT);
		bg.x = 0;
		bg.y = pos;
		add(bg);

		track = new ColorBlock(width - 8, 1, 0xFF222222);
		track.x = 4;
		track.y = pos + SLIDER_HEIGHT/2f;
		add(track);

		knob = Chrome.get(Chrome.Type.RED_BUTTON);
		knob.size(4, 9);
		knob.y = track.y - 4;
		add(knob);

		if (PlayerPrompts.isRemoteTarget()){
			int sections = Math.min(SECTIONS, max);
			float w = width / (float) sections;
			for (int i = 0; i < sections; i++){
				final int value = sections == 1 ? max : 1 + Math.round(i * (max - 1) / (float)(sections - 1));
				Button section = new Button(){
					@Override
					protected void onClick() {
						setAmount(value);
					}
				};
				section.setRect(i * w, pos, w, SLIDER_HEIGHT);
				add(section);
			}
		} else {
			PointerArea area = new PointerArea(0, pos, width, SLIDER_HEIGHT){
				@Override
				protected void onPointerDown( PointerEvent event ) {
					setAmount(valueAt(event));
				}

				@Override
				protected void onDrag( PointerEvent event ) {
					setAmount(valueAt(event));
				}
			};
			add(area);
		}
		pos += SLIDER_HEIGHT + MARGIN;

		//fine steps and the chosen amount
		RedButton less = new RedButton("-"){
			@Override
			protected void onClick() {
				setAmount(amount - 1);
			}
		};
		less.setRect(0, pos, BTN_HEIGHT, BTN_HEIGHT);
		add(less);

		RedButton more = new RedButton("+"){
			@Override
			protected void onClick() {
				setAmount(amount + 1);
			}
		};
		more.setRect(width - BTN_HEIGHT, pos, BTN_HEIGHT, BTN_HEIGHT);
		add(more);

		amountTxt = PixelScene.renderTextBlock(9);
		amountTxt.hardlight(TITLE_COLOR);
		add(amountTxt);
		amountTxt.setPos(0, pos + (BTN_HEIGHT - 9) / 2f);
		pos += BTN_HEIGHT + MARGIN;

		RedButton give = new RedButton(Messages.get(this, "give")){
			@Override
			protected void onClick() {
				hide();
				if (WndGiveAmount.this.item instanceof Waterskin){
					CoopItems.giveDew(WndGiveAmount.this.hero, (Waterskin) WndGiveAmount.this.item, amount);
				} else {
					CoopItems.give(WndGiveAmount.this.hero, WndGiveAmount.this.item, amount);
				}
			}
		};
		give.setRect(0, pos, width, BTN_HEIGHT);
		add(give);
		pos += BTN_HEIGHT;

		resize(width, (int) pos);
		setAmount(amount);
	}

	private int valueAt( PointerEvent event ){
		PointF p = camera().screenToCamera((int) event.current.x, (int) event.current.y);
		float f = GameMath.gate(0, (p.x - track.x) / track.width(), 1);
		return 1 + Math.round(f * (max - 1));
	}

	private void setAmount( int value ){
		amount = (int) GameMath.gate(1, value, max);
		knob.x = track.x - 2 + (max > 1 ? track.width() * (amount - 1) / (max - 1) : track.width());
		PixelScene.align(knob);
		amountTxt.text(amount + "/" + max);
		amountTxt.setPos((width - amountTxt.width()) / 2f, amountTxt.top());
		PixelScene.align(amountTxt);
	}
}
