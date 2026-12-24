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

import com.shatteredpixel.shatteredpixeldungeon.Assets;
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
import com.shatteredpixel.shatteredpixeldungeon.ui.ScrollPane;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;

import com.watabou.noosa.audio.Sample;
import com.watabou.noosa.ui.Component;

import java.io.IOException;
import java.util.ArrayList;

//the slot to save the running game in: the slot gets a copy of the game, which stays as it is while the
//run goes on in its autosave slot (GamesInProgress.useAutoSlot). The slot the game was loaded from is marked.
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

		final ArrayList<RedButton> rows = new ArrayList<>();
		ScrollPane list = new ScrollPane( new Component() ){
			@Override
			public void onClick( float x, float y ) {
				for (int i = 0; i < rows.size(); i++){
					if (rows.get( i ).inside( x, y )){
						Sample.INSTANCE.play( Assets.Sounds.CLICK );
						choose( i + 1 );
						return;
					}
				}
			}
		};
		add( list );
		float pos = 0;
		for (int slot = 1; slot <= GamesInProgress.MAX_SLOTS; slot++){
			RedButton btn = new RedButton( label( slot ), 6 );
			btn.multiline = true;
			if (slot == GamesInProgress.loadedSlot) btn.textColor( Window.TITLE_COLOR );
			btn.setRect( 0, pos, WIDTH - 4, BTN_HEIGHT );
			//the list handles the taps, so that it can be scrolled from everywhere
			btn.active = false;
			list.content().add( btn );
			rows.add( btn );
			pos = btn.bottom() + GAP;
		}
		list.content().setSize( WIDTH - 4, pos );

		float top = title.bottom() + 2*GAP;
		float height = Math.min( pos, PixelScene.uiCamera.height * 0.75f - top );
		resize( WIDTH, (int) (top + height) );
		list.setRect( 0, top, WIDTH, height );
		list.scrollTo( 0, Math.max( 0, (GamesInProgress.loadedSlot - 2) * (BTN_HEIGHT + GAP) ) );
	}

	private void choose( final int slot ){
		if (slot == GamesInProgress.loadedSlot || GamesInProgress.check( slot ) == null){
			askTitle( slot );
			return;
		}
		GameScene.show( new WndOptions( Messages.get(WndSaveSlot.class, "overwrite_title", slot),
				Messages.get(WndSaveSlot.class, "overwrite_body"),
				Messages.get(WndSaveSlot.class, "overwrite_yes"),
				Messages.get(WndSaveSlot.class, "overwrite_no") ){
			@Override
			protected void onSelect( int index ) {
				if (index == 0) askTitle( slot );
			}
		} );
	}

	private void askTitle( final int slot ){
		GameScene.show( new WndTextInput( Messages.get(WndSaveSlot.class, "name_title", slot),
				Messages.get(WndSaveSlot.class, "name_body"), Dungeon.title, 24, false,
				Messages.get(WndSaveSlot.class, "name_save"), Messages.get(WndSaveSlot.class, "name_cancel"), false ){
			@Override
			public void onSelect( boolean positive, String text ) {
				if (!positive) return;
				Dungeon.title = text == null ? "" : text.trim();
				save( slot );
			}
		} );
	}

	private static String stateOf( GamesInProgress.Info info ){
		if (info == null) return Messages.get(WndSaveSlot.class, "empty");
		String title = info.title.isEmpty() ? "" : info.title + "\n";
		if (info.coopClass != null){
			return title + Messages.get(WndSaveSlot.class, "info_coop", info.heroClass.title(), info.level,
					info.coopClass.title(), info.coopLevel, info.depth);
		} else {
			return title + Messages.get(WndSaveSlot.class, "info", info.heroClass.title(), info.level, info.depth);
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
