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

import com.shatteredpixel.shatteredpixeldungeon.coop.BalanceParam;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.OptionSlider;
import com.shatteredpixel.shatteredpixeldungeon.ui.RedButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.watabou.noosa.ui.Component;

import java.util.ArrayList;

/**
 * The difficulty of a new coop game (E52, E81): three presets, and every value of BalanceParam on pages
 * by subject. It only applies to the next new game, a running game keeps its values (E55).
 */
public class WndCoopBalance extends Window {

	private static final int WIDTH = 150;
	private static final int GAP = 2;
	private static final int SLIDER_HEIGHT = 24;
	private static final int BTN_HEIGHT = 18;
	private static final int MAX_PER_PAGE = 5;
	private static final int MIN_PER_PAGE = 2;
	//title, difficulties, info, page buttons and the close button
	private static final int FRAME_HEIGHT = 90;

	//the page stays when the window is opened again
	private static int page = 0;

	private final ArrayList<BalanceParam[]> pages = new ArrayList<>();
	private final ArrayList<Component> shown = new ArrayList<>();
	private final RedButton[] presets = new RedButton[BalanceParam.Difficulty.values().length];
	private RenderedTextBlock state;
	private RenderedTextBlock pageTitle;
	private float slidersTop;

	public WndCoopBalance(){
		super();

		//as many sliders as fit on this screen
		int perPage = (int) ((PixelScene.uiCamera.height - FRAME_HEIGHT) / (SLIDER_HEIGHT + GAP));
		perPage = Math.max( MIN_PER_PAGE, Math.min( MAX_PER_PAGE, perPage ) );

		for (BalanceParam.Group g : BalanceParam.Group.values()){
			ArrayList<BalanceParam> params = new ArrayList<>();
			for (BalanceParam p : BalanceParam.values()){
				if (p.group == g) params.add( p );
			}
			for (int i = 0; i < params.size(); i += perPage){
				pages.add( params.subList( i, Math.min( i + perPage, params.size() ) ).toArray( new BalanceParam[0] ) );
			}
		}
		page = Math.min( page, pages.size() - 1 );

		RenderedTextBlock title = PixelScene.renderTextBlock( Messages.get( this, "title" ), 9 );
		title.hardlight( TITLE_COLOR );
		title.maxWidth( WIDTH );
		title.setPos( (WIDTH - title.width()) / 2f, 0 );
		add( title );

		float y = title.bottom() + 2*GAP;
		float width = (WIDTH - 2*GAP) / 3f;
		for (BalanceParam.Difficulty d : BalanceParam.Difficulty.values()){
			final BalanceParam.Difficulty difficulty = d;
			RedButton btn = new RedButton( Messages.get( this, "difficulty_" + d.name().toLowerCase( java.util.Locale.ENGLISH ) ), 7 ){
				@Override
				protected void onClick() {
					BalanceParam.choosePreset( difficulty );
					showPage();
				}
			};
			btn.setRect( d.ordinal() * (width + GAP), y, width, BTN_HEIGHT );
			add( btn );
			presets[d.ordinal()] = btn;
		}
		y += BTN_HEIGHT + GAP;

		state = PixelScene.renderTextBlock( 6 );
		state.maxWidth( WIDTH );
		state.setPos( 0, y );
		add( state );
		//up to two lines
		y += 14 + GAP;

		RedButton prev = new RedButton( "<", 7 ){
			@Override
			protected void onClick() {
				page = (page + pages.size() - 1) % pages.size();
				showPage();
			}
		};
		prev.setRect( 0, y, 18, BTN_HEIGHT );
		add( prev );

		RedButton next = new RedButton( ">", 7 ){
			@Override
			protected void onClick() {
				page = (page + 1) % pages.size();
				showPage();
			}
		};
		next.setRect( WIDTH - 18, y, 18, BTN_HEIGHT );
		add( next );

		pageTitle = PixelScene.renderTextBlock( 7 );
		pageTitle.hardlight( TITLE_COLOR );
		add( pageTitle );
		pageTitle.setPos( 20, y + 5 );

		slidersTop = y + BTN_HEIGHT + GAP;

		float closeTop = slidersTop + perPage * (SLIDER_HEIGHT + GAP);
		RedButton close = new RedButton( Messages.get( this, "close" ) ){
			@Override
			protected void onClick() {
				hide();
			}
		};
		close.setRect( 0, closeTop, WIDTH, BTN_HEIGHT );
		add( close );

		resize( WIDTH, (int) close.bottom() );
		showPage();
	}

	private void showPage(){
		for (Component c : shown){
			c.killAndErase();
			c.destroy();
		}
		shown.clear();

		BalanceParam[] params = pages.get( page );
		pageTitle.text( Messages.get( this, "group_" + params[0].group.name().toLowerCase( java.util.Locale.ENGLISH ) )
				+ " (" + (page + 1) + "/" + pages.size() + ")" );
		pageTitle.setPos( (WIDTH - pageTitle.width()) / 2f, pageTitle.top() );

		float y = slidersTop;
		for (final BalanceParam p : params){
			OptionSlider slider = new OptionSlider( label( p, p.chosen() ), text( p, p.min ), text( p, p.max ),
					0, (p.max - p.min) / p.step ){
				@Override
				protected void onChange() {
					int value = p.min + getSelectedValue() * p.step;
					p.choose( value );
					setTitle( label( p, value ) );
					refreshState();
				}
			};
			slider.setRect( 0, y, WIDTH, SLIDER_HEIGHT );
			slider.setSelectedValue( (p.chosen() - p.min) / p.step );
			add( slider );
			shown.add( slider );
			y += SLIDER_HEIGHT + GAP;
		}
		refreshState();
	}

	private void refreshState(){
		BalanceParam.Difficulty chosen = BalanceParam.chosenPreset();
		for (BalanceParam.Difficulty d : BalanceParam.Difficulty.values()){
			presets[d.ordinal()].textColor( d == chosen ? TITLE_COLOR : WHITE );
		}
		state.text( chosen == null ? Messages.get( this, "own_values" ) : Messages.get( this, "info" ) );
	}

	private String label( BalanceParam p, int value ){
		return Messages.get( this, "param_" + p.key() ) + ": " + text( p, value );
	}

	private static String text( BalanceParam p, int value ){
		switch (p.unit){
			case PERCENT:
				return value + "%";
			case TIMES:
				return "x" + value;
			default:
				return Integer.toString( value );
		}
	}
}
