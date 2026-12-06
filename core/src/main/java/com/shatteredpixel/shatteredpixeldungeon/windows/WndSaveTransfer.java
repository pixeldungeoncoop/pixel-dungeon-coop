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

import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.coop.SaveTransfer;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.CoopInvite;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.TitleScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.watabou.noosa.Game;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Save data from the coop menu: export all of it as one file (to another device or the renamed app),
 * or import such a file. A file opened with the game arrives the same way (Net.routeIncoming → askImport).
 */
public class WndSaveTransfer extends WndOptions {

	public WndSaveTransfer(){
		super( Icons.get( Icons.DATA ),
				Messages.get( WndSaveTransfer.class, "title" ),
				Messages.get( WndSaveTransfer.class, "message" ),
				Messages.get( WndSaveTransfer.class, "export" ),
				Messages.get( WndSaveTransfer.class, "import" ) );
	}

	@Override
	protected void onSelect( int index ) {
		if (index == 0){
			export();
		} else {
			//the chosen file comes back through CoopInvite.receive, like a file opened with the game
			CoopInvite.openFile();
		}
	}

	private static void export(){
		String text;
		try {
			text = SaveTransfer.export();
		} catch (Exception e){
			Game.reportException( e );
			show( Messages.get( WndSaveTransfer.class, "export_failed" ) );
			return;
		}
		if (text == null){
			show( Messages.get( WndSaveTransfer.class, "nothing" ) );
			return;
		}
		String result = Game.platform.shareFile( SaveTransfer.fileName(), CoopInvite.MIME_TYPE,
				text.getBytes( StandardCharsets.UTF_8 ), Messages.get( WndSaveTransfer.class, "share_text" ) );
		//null: the share dialog is open (Android); a path: saved there (desktop); empty: it didn't work
		if (result != null){
			show( result.isEmpty() ? Messages.get( WndSaveTransfer.class, "export_failed" )
					: Messages.get( WndSaveTransfer.class, "saved", result ) );
		}
	}

	//asks before an export replaces save data on this device
	public static void askImport( String text ){
		final Map<String, byte[]> files = SaveTransfer.read( text );
		if (files == null){
			show( Messages.get( WndSaveTransfer.class, "invalid" ) );
			return;
		}
		ShatteredPixelDungeon.scene().addToFront( new WndOptions( Icons.get( Icons.WARNING ),
				Messages.get( WndSaveTransfer.class, "import" ),
				Messages.get( WndSaveTransfer.class, "import_confirm", SaveTransfer.slotCount( files ) ),
				Messages.get( WndSaveTransfer.class, "import_yes" ),
				Messages.get( WndSaveTransfer.class, "import_no" ) ){
			@Override
			protected void onSelect( int index ) {
				if (index != 0) return;
				try {
					SaveTransfer.apply( files );
				} catch (Exception e){
					Game.reportException( e );
					show( Messages.get( WndSaveTransfer.class, "import_failed" ) );
					return;
				}
				//the title screen is built again, so it shows the imported games
				ShatteredPixelDungeon.switchScene( TitleScene.class, new Game.SceneChangeCallback() {
					@Override
					public void beforeCreate() { }

					@Override
					public void afterCreate() {
						show( Messages.get( WndSaveTransfer.class, "import_done" ) );
					}
				} );
			}
		} );
	}

	private static void show( String msg ){
		ShatteredPixelDungeon.scene().addToFront( new WndMessage( msg ) );
	}
}
