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

package com.shatteredpixel.shatteredpixeldungeon.ui;

import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.coop.CoopUI;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.watabou.noosa.ui.Component;
import com.watabou.utils.Signal;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Pattern;

public class GameLog extends Component implements Signal.Listener<String> {

	private static final int MAX_LINES = 3;

	private static final Pattern PUNCTUATION = Pattern.compile( ".*[.,;?! ]$" );

	private RenderedTextBlock lastEntry;
	private int lastColor;
	private int lastHlColor = -1;

	private static ArrayList<Entry> entries = new ArrayList<>();

	//everything since the start of the run for the window, the lines above are only what fits on the screen
	private static final int MAX_HISTORY = 5000;
	private static final ArrayList<Entry> history = new ArrayList<>();
	private static final SimpleDateFormat TIME = new SimpleDateFormat( "HH:mm", Locale.ROOT );

	private static void addToHistory( Entry entry ){
		synchronized (history){
			history.add( entry );
			if (history.size() > MAX_HISTORY) history.remove( 0 );
		}
	}

	public static ArrayList<Entry> history(){
		synchronized (history){
			return new ArrayList<>( history );
		}
	}

	public GameLog() {
		super();
		GLog.update.replace( this );

		recreateLines();
	}
	
	private static ArrayList<String> textsToAdd = new ArrayList<>();
	
	@Override
	public synchronized void update() {

		synchronized (textsToAdd){
			if (!textsToAdd.isEmpty()){
				int maxLines = SPDSettings.interfaceSize() > 0 ? 5 : 3;
				for (String text : textsToAdd){
					if (length != entries.size()){
						clear();
						recreateLines();
					}

					if (text.equals( GLog.NEW_LINE )){
						lastEntry = null;
						continue;
					}

					int color = CharSprite.DEFAULT;
					if (text.startsWith( GLog.POSITIVE )) {
						text = text.substring( GLog.POSITIVE.length() );
						color = CharSprite.POSITIVE;
					} else
					if (text.startsWith( GLog.NEGATIVE )) {
						text = text.substring( GLog.NEGATIVE.length() );
						color = CharSprite.NEGATIVE;
					} else
					if (text.startsWith( GLog.WARNING )) {
						text = text.substring( GLog.WARNING.length() );
						color = CharSprite.WARNING;
					} else
					if (text.startsWith( GLog.HIGHLIGHT )) {
						text = text.substring( GLog.HIGHLIGHT.length() );
						color = CharSprite.NEUTRAL;
					}

					//coop: a player's lines in their colour, the colour says whose they are (no "P1:" needed).
					//Red warnings stay red. Names of the other player are highlighted in their colour.
					int owner = CoopUI.logPlayer( text );
					if (owner >= 0 && text.startsWith( CoopUI.logName( owner ) + ": " )){
						text = text.substring( CoopUI.logName( owner ).length() + 2 );
						if (color != CharSprite.NEGATIVE) color = CoopUI.logColor( owner );
					}
					int highlighted = -1;
					for (int p = 0; p < 4 && highlighted < 0; p++){
						if (text.indexOf("" + CoopUI.LOG_TAG + (char)('0' + p)) >= 0 && CoopUI.logColor(p) != color) highlighted = p;
					}
					int hlColor = highlighted >= 0 ? CoopUI.logColor( highlighted ) : -1;
					text = CoopUI.resolveLogTags( text, highlighted );

					//every message is an entry of its own, with the time it happened on this device
					text = TIME.format( new Date() ) + " " + text;

					lastEntry = PixelScene.renderTextBlock( text, 6 );
					lastEntry.hardlight( color );
					lastColor = color;
					lastHlColor = hlColor;
					add( lastEntry );

					Entry entry = new Entry( text, color, hlColor );
					entries.add( entry );
					addToHistory( entry );

					if (length > 0) {
						int nLines;
						do {
							nLines = 0;
							for (int i = 0; i < length-1; i++) {
								nLines += ((RenderedTextBlock) members.get(i)).nLines;
							}

							if (nLines > maxLines) {
								RenderedTextBlock r = ((RenderedTextBlock) members.get(0));
								remove(r);
								r.destroy();

								entries.remove( 0 );
							}
						} while (nLines > maxLines);
						if (entries.isEmpty()) {
							lastEntry = null;
						}
					}
				}

				layout();
				textsToAdd.clear();
			}
		}
		super.update();
	}
	
	private synchronized void recreateLines() {
		for (Entry entry : entries) {
			lastEntry = PixelScene.renderTextBlock( entry.text, 6 );
			lastEntry.hardlight( lastColor = entry.color );
			lastHlColor = entry.hlColor;
			add( lastEntry );
		}
	}

	public synchronized void newLine() {
		lastEntry = null;
	}

	@Override
	public boolean onSignal( String text ) {
		synchronized (textsToAdd) {
			textsToAdd.add(text);
		}
		return false;
	}

	@Override
	protected void layout() {
		float pos = y;
		for (int i=length-1; i >= 0; i--) {
			RenderedTextBlock entry = (RenderedTextBlock)members.get( i );
			//only coop player names are highlighted, other underscores stay text
			int hl = i < entries.size() ? entries.get(i).hlColor : -1;
			if (hl >= 0) entry.setHightlighting(true, hl);
			else entry.setHightlighting(false);
			entry.maxWidth((int)width);
			entry.setPos(x, pos-entry.height());
			pos -= entry.height()+2;
		}
	}

	//the log grows upwards from its position, this is the top of the highest line
	public synchronized float textTop(){
		float top = y;
		for (int i = 0; i < length; i++){
			if (members.get(i) instanceof RenderedTextBlock) top = Math.min(top, ((RenderedTextBlock) members.get(i)).top());
		}
		return top;
	}

	public static class Entry {
		public String text;
		public int color;
		public int hlColor;
		public Entry( String text, int color, int hlColor ) {
			this.text = text;
			this.color = color;
			this.hlColor = hlColor;
		}
	}

	public static void wipe() {
		synchronized (textsToAdd) {
			entries.clear();
			textsToAdd.clear();
		}
		synchronized (history) {
			history.clear();
		}
	}
}
