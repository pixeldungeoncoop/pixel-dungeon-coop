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
package com.shatteredpixel.shatteredpixeldungeon.windows;

import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.MqttRelay;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.RedButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;

import java.util.ArrayList;

/**
 * The relay brokers of online coop (MqttRelay), from the coop menu: the built-in ones are entered
 * at first, the player can delete them and add others. Changes apply to the next hosted or joined game.
 */
public class WndCoopBrokers extends Window {

	private static final int WIDTH = 130;
	private static final int GAP = 2;
	private static final int BTN_HEIGHT = 18;
	private static final int ROW_HEIGHT = 14;
	private static final int DEL_WIDTH = 16;

	public WndCoopBrokers(){
		super();
		final ArrayList<String> urls = MqttRelay.configured();

		RenderedTextBlock title = PixelScene.renderTextBlock(Messages.get(this, "title"), 9);
		title.hardlight(TITLE_COLOR);
		title.maxWidth(WIDTH);
		title.setPos((WIDTH - title.width())/2f, 0);
		add(title);

		RenderedTextBlock info = PixelScene.renderTextBlock(Messages.get(this, "info"), 6);
		info.maxWidth(WIDTH);
		info.setPos(0, title.bottom() + 2*GAP);
		add(info);

		float y = info.bottom() + 2*GAP;

		if (urls.isEmpty()){
			RenderedTextBlock none = PixelScene.renderTextBlock(Messages.get(this, "none"), 6);
			none.hardlight(0xFFFF44);
			none.maxWidth(WIDTH);
			none.setPos(0, y);
			add(none);
			y = none.bottom() + 2*GAP;
		}

		for (final String url : urls){
			RedButton del = new RedButton("X", 7){
				@Override
				protected void onClick() {
					ArrayList<String> changed = MqttRelay.configured();
					changed.remove(url);
					MqttRelay.saveConfigured(changed);
					reopen();
				}
			};
			del.setRect(WIDTH - DEL_WIDTH, y, DEL_WIDTH, ROW_HEIGHT);
			add(del);

			//the scheme is always the same, the name and port are what matters
			RenderedTextBlock line = PixelScene.renderTextBlock(url.substring("mqtts://".length()), 6);
			line.maxWidth(WIDTH - DEL_WIDTH - GAP);
			line.setPos(0, y + (ROW_HEIGHT - line.height())/2f);
			add(line);

			y = Math.max(del.bottom(), line.bottom()) + GAP;
		}

		RedButton btnAdd = new RedButton(Messages.get(this, "add")){
			@Override
			protected void onClick() {
				askNew("");
			}
		};
		btnAdd.enable(urls.size() < MqttRelay.MAX_BROKERS);
		btnAdd.setRect(0, y + GAP, WIDTH, BTN_HEIGHT);
		add(btnAdd);

		float half = (WIDTH - GAP) / 2f;
		RedButton btnReset = new RedButton(Messages.get(this, "reset"), 7){
			@Override
			protected void onClick() {
				SPDSettings.coopBrokersReset();
				reopen();
			}
		};
		btnReset.setRect(0, btnAdd.bottom() + GAP, half, BTN_HEIGHT);
		add(btnReset);

		RedButton btnClose = new RedButton(Messages.get(this, "close"), 7){
			@Override
			protected void onClick() {
				hide();
			}
		};
		btnClose.setRect(half + GAP, btnAdd.bottom() + GAP, half, BTN_HEIGHT);
		add(btnClose);

		resize(WIDTH, (int)btnClose.bottom());
	}

	private void reopen(){
		hide();
		ShatteredPixelDungeon.scene().addToFront(new WndCoopBrokers());
	}

	//asks for a broker, again with the same text if it isn't valid
	private void askNew( String initial ){
		ShatteredPixelDungeon.scene().addToFront(new WndTextInput(
				Messages.get(WndCoopBrokers.class, "add"),
				Messages.get(WndCoopBrokers.class, "add_info", MqttRelay.DEFAULT_PORT),
				initial, 120, false,
				Messages.get(WndCoopBrokers.class, "add_yes"),
				Messages.get(WndCoopBrokers.class, "add_no")){
			@Override
			public void onSelect( boolean positive, String text ) {
				if (!positive || text == null || text.trim().isEmpty()) return;
				final String url = MqttRelay.normalizeUrl(text);
				if (url == null){
					final String typed = text;
					ShatteredPixelDungeon.scene().addToFront(new WndMessage(
							Messages.get(WndCoopBrokers.class, "invalid", text.trim())){
						@Override
						public void hide() {
							super.hide();
							askNew(typed);
						}
					});
					return;
				}
				ArrayList<String> changed = MqttRelay.configured();
				if (!changed.contains(url)) changed.add(url);
				MqttRelay.saveConfigured(changed);
				reopen();
			}
		});
	}
}
