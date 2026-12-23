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

import com.shatteredpixel.shatteredpixeldungeon.coop.CoopInput;
import com.shatteredpixel.shatteredpixeldungeon.coop.Party;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.RedButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.watabou.utils.GameMath;

/** A long press on the wait button: for how many turns the hero waits. */
public class WndWait extends Window {

	public static final int MAX = 999;

	private static final int WIDTH = 120, BTN_HEIGHT = 18, GAP = 2;

	//the last choice is offered again
	private static int turns = 10;

	private final RedButton number;

	public WndWait(){
		RenderedTextBlock title = PixelScene.renderTextBlock( Messages.get( this, "title" ), 9 );
		title.hardlight( TITLE_COLOR );
		title.maxWidth( WIDTH );
		title.setPos( (WIDTH - title.width()) / 2, GAP );
		add( title );

		RenderedTextBlock text = PixelScene.renderTextBlock( Messages.get( this, "message" ), 6 );
		text.maxWidth( WIDTH );
		text.setPos( 0, title.bottom() + 2 * GAP );
		add( text );

		float top = text.bottom() + 2 * GAP;
		int small = 21, middle = WIDTH - 4 * (small + GAP);
		step( -10, 0, top, small );
		step( -1, small + GAP, top, small );
		number = new RedButton( "" ){
			@Override
			protected void onClick() {
				type();
			}
		};
		number.setRect( 2 * (small + GAP), top, middle, BTN_HEIGHT );
		add( number );
		step( 1, WIDTH - 2 * small - GAP, top, small );
		step( 10, WIDTH - small, top, small );
		set( turns );

		RedButton wait = new RedButton( Messages.get( this, "wait" ) ){
			@Override
			protected void onClick() {
				hide();
				if (canAct()) CoopInput.waitTurns( turns );
			}
		};
		wait.setRect( 0, number.bottom() + 2 * GAP, WIDTH, BTN_HEIGHT );
		add( wait );

		RedButton rest = new RedButton( Messages.get( this, "rest" ) ){
			@Override
			protected void onClick() {
				hide();
				if (canAct()) CoopInput.rest( true );
			}
		};
		rest.setRect( 0, wait.bottom() + GAP, WIDTH, BTN_HEIGHT );
		add( rest );

		resize( WIDTH, (int) rest.bottom() );
	}

	//the turn may have ended while the window was open
	private static boolean canAct(){
		return Party.inRun() && Party.local().ready;
	}

	private void step( int change, float x, float y, float width ){
		RedButton button = new RedButton( (change > 0 ? "+" : "") + change ){
			@Override
			protected void onClick() {
				//from 1 on to 10, 20 and so on
				set( turns == 1 && change == 10 ? 10 : turns + change );
			}
		};
		button.setRect( x, y, width, BTN_HEIGHT );
		add( button );
	}

	private void set( int value ){
		turns = (int) GameMath.gate( 1, value, MAX );
		number.text( Integer.toString( turns ) );
	}

	private void type(){
		GameScene.show( new WndTextInput( Messages.get( this, "title" ), null, Integer.toString( turns ), 3, false,
				Messages.get( this, "ok" ), Messages.get( this, "cancel" ) ){
			@Override
			public void onSelect( boolean positive, String text ) {
				if (!positive) return;
				try {
					WndWait.this.set( Integer.parseInt( text.trim() ) );
				} catch (NumberFormatException e){
					//not a number: nothing changes
				}
			}
		} );
	}
}
