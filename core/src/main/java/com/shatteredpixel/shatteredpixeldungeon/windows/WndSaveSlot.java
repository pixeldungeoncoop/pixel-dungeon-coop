/*
 * Pixel Dungeon
 * Copyright (C) 2012-2015 Oleg Dolya
 *
 * Shattered Pixel Dungeon
 * Copyright (C) 2014-2026 Evan Debenham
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

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.GamesInProgress;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.coop.CoopSaves;
import com.shatteredpixel.shatteredpixeldungeon.coop.Party;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.RedButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;

import java.io.IOException;

//the slot to save the running game in: the slot gets a copy of the game, which stays as it is while the
//run goes on in the autosave slot (GamesInProgress.AUTO_SLOT). The slot the game was loaded from is marked.
public class WndSaveSlot extends Window {

	private static final int WIDTH		= 140;
	private static final int BTN_HEIGHT	= 20;
	private static final int GAP		= 2;

	public WndSaveSlot() {

		super();

		RenderedTextBlock title = PixelScene.renderTextBlock( Messages.get(this, "title"), 9 );
		title.hardlight( Window.TITLE_COLOR );
		title.maxWidth( WIDTH );
		title.setPos( (WIDTH - title.width()) / 2, 0 );
		add( title );

		float pos = title.bottom() + 2*GAP;
		for (int i = 1; i <= GamesInProgress.MAX_SLOTS; i++){
			final int slot = i;
			RedButton btn = new RedButton( label( slot ), 7 ) {
				@Override
				protected void onClick() {
					if (slot == GamesInProgress.loadedSlot || GamesInProgress.check( slot ) == null){
						save( slot );
					} else {
						GameScene.show( new WndOptions( Messages.get(WndSaveSlot.class, "overwrite_title", slot),
								Messages.get(WndSaveSlot.class, "overwrite_body"),
								Messages.get(WndSaveSlot.class, "overwrite_yes"),
								Messages.get(WndSaveSlot.class, "overwrite_no") ){
							@Override
							protected void onSelect( int index ) {
								if (index == 0) save( slot );
							}
						});
					}
				}
			};
			btn.multiline = true;
			if (slot == GamesInProgress.loadedSlot) btn.textColor( Window.TITLE_COLOR );
			add( btn );
			btn.setRect( 0, pos, WIDTH, BTN_HEIGHT );
			pos = btn.bottom() + GAP;
		}

		resize( WIDTH, (int)(pos - GAP) );
	}

	private static String stateOf( GamesInProgress.Info info ){
		if (info == null){
			return Messages.get(WndSaveSlot.class, "empty");
		} else if (info.coopClass != null){
			return Messages.get(WndSaveSlot.class, "info_coop", info.heroClass.title(), info.level,
					info.coopClass.title(), info.coopLevel, info.depth);
		} else {
			return Messages.get(WndSaveSlot.class, "info", info.heroClass.title(), info.level, info.depth);
		}
	}

	private static String label( int slot ){
		String state = stateOf( GamesInProgress.check( slot ) );
		if (slot == GamesInProgress.loadedSlot){
			return Messages.get(WndSaveSlot.class, "slot_current", slot, state);
		} else {
			return Messages.get(WndSaveSlot.class, "slot", slot, state);
		}
	}

	//a new game replaces the autosave: asks first if there is one, then runs start
	public static void confirmNewGame( final Runnable start ){
		GamesInProgress.Info auto = GamesInProgress.check( GamesInProgress.AUTO_SLOT );
		if (auto == null){
			start.run();
			return;
		}
		ShatteredPixelDungeon.scene().addToFront( new WndOptions( Messages.get(WndSaveSlot.class, "new_game_title"),
				Messages.get(WndSaveSlot.class, "new_game_body", stateOf( auto )),
				Messages.get(WndSaveSlot.class, "new_game_yes"),
				Messages.get(WndSaveSlot.class, "overwrite_no") ){
			@Override
			protected void onSelect( int index ) {
				if (index == 0) start.run();
			}
		});
	}

	private void save( int slot ){
		hide();
		try {
			//like GameScene.onPause, the hero's turn may still be processing
			if (!Party.local().ready && ShatteredPixelDungeon.scene() instanceof GameScene) {
				((GameScene) ShatteredPixelDungeon.scene()).waitForActorThread(500, false);
			}
			Dungeon.saveAll();
			if (slot != GamesInProgress.curSlot && !CoopSaves.copySlot( GamesInProgress.curSlot, slot )){
				return;
			}
			if (GamesInProgress.isAutoSlot( GamesInProgress.curSlot )) GamesInProgress.loadedSlot = slot;
			GLog.p( Messages.get(WndSaveSlot.class, "saved", slot) );
		} catch (IOException e) {
			ShatteredPixelDungeon.reportException(e);
		}
	}
}
