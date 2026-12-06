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

import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.GameLog;
import com.shatteredpixel.shatteredpixeldungeon.ui.RedButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.ScrollPane;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.watabou.noosa.ui.Component;

import java.util.ArrayList;

/**
 * The whole game log, opened by tapping the log. Older entries are added on request: a long run
 * has thousands of lines, which are too many to lay out at once.
 */
public class WndGameLog extends Window {

	private static final int WIDTH_P = 135;
	private static final int WIDTH_L = 220;
	private static final int BTN_HEIGHT = 16;
	private static final int GAP = 2;
	private static final int PAGE = 150;

	private final ArrayList<GameLog.Entry> entries = GameLog.history();
	private int shown = 0;

	private final int width;
	private final int height;
	private final ScrollPane pane;
	private final RedButton older;

	public WndGameLog(){
		super();
		width = PixelScene.landscape() ? WIDTH_L : WIDTH_P;
		height = (int) (PixelScene.uiCamera.height * 0.8f);

		RenderedTextBlock title = PixelScene.renderTextBlock( Messages.get( this, "title" ), 9 );
		title.hardlight( TITLE_COLOR );
		title.setPos( (width - title.width()) / 2f, 0 );
		add( title );

		older = new RedButton( "", 7 ){
			@Override
			protected void onClick() {
				showMore();
			}
		};
		older.setRect( 0, title.bottom() + GAP, width, BTN_HEIGHT );
		add( older );

		pane = new ScrollPane( new Component() );
		add( pane );

		resize( width, height );
		showMore();
	}

	private void showMore(){
		float before = pane.content().height();
		shown = Math.min( entries.size(), shown + PAGE );
		older.text( Messages.get( this, "older", entries.size() - shown ) );
		older.enable( shown < entries.size() );

		Component content = pane.content();
		content.clear();
		float y = 0;
		for (int i = entries.size() - shown; i < entries.size(); i++){
			GameLog.Entry e = entries.get( i );
			RenderedTextBlock line = PixelScene.renderTextBlock( e.text, 6 );
			line.maxWidth( width - 4 );
			line.hardlight( e.color );
			if (e.hlColor >= 0) line.setHightlighting( true, e.hlColor );
			else line.setHightlighting( false );
			line.setPos( 0, y );
			content.add( line );
			y = line.bottom() + GAP;
		}
		content.setSize( width, y );

		float top = older.bottom() + GAP;
		pane.setRect( 0, top, width, height - top );
		//the newest entries first, after loading older ones the view stays where it was
		float target = before == 0 ? y - pane.height() : y - before - pane.height();
		pane.scrollTo( 0, Math.max( 0, target ) );
	}
}
