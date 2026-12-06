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

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetHost;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.Net;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetSession;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.PlayerPrompts;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.TurnBanner;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.noosa.Game;

import com.watabou.noosa.audio.Sample;
import java.util.regex.Pattern;

/**
 * Presentation helpers for coop: player names, colours and the switch of the controlled hero.
 */
public class CoopUI {

	//player 1 blue, player 2 orange
	private static final int[] COLORS = new int[]{ 0x4D9BFF, 0xFF8A4D };

	public static int color( Hero hero ){
		int idx = Math.max(0, Party.indexOf(hero));
		return COLORS[idx % COLORS.length];
	}

	public static int playerNumber( Hero hero ){
		return Math.max(0, Party.indexOf(hero)) + 1;
	}

	public static String name( Hero hero ){
		return Messages.get(CoopUI.class, "player", playerNumber(hero));
	}

	public static String shortName( Hero hero ){
		return Messages.get(CoopUI.class, "player_short", playerNumber(hero));
	}

	/*
	 * Log lines name players with a tag instead of a finished name. Online the host's lines go to the
	 * client as they are, so every device shows the name in its own language (S1/P1) and its colour.
	 */
	public static final char LOG_TAG = '\u0001';

	//a player's name in a log message
	public static String logName( Hero hero ){
		return logName( Math.max(0, Party.indexOf(hero)) );
	}

	public static String logName( int player ){
		return LOG_TAG + "" + (char)('0' + player);
	}

	//index of the first player named in a log line, -1 if none
	public static int logPlayer( String text ){
		int i = text.indexOf(LOG_TAG);
		return i >= 0 && i + 1 < text.length() ? text.charAt(i + 1) - '0' : -1;
	}

	public static int logColor( int player ){
		return COLORS[Math.max(0, player) % COLORS.length];
	}

	//replaces the tags with names, the names of one player can be marked for highlighting
	public static String resolveLogTags( String text, int highlighted ){
		if (text.indexOf(LOG_TAG) < 0) return text;
		StringBuilder sb = new StringBuilder(text.length() + 8);
		for (int i = 0; i < text.length(); i++){
			char c = text.charAt(i);
			if (c == LOG_TAG && i + 1 < text.length()){
				int player = text.charAt(++i) - '0';
				String name = Messages.get(CoopUI.class, "player_short", player + 1);
				sb.append(player == highlighted ? "_" + name + "_" : name);
			} else {
				sb.append(c);
			}
		}
		return sb.toString();
	}

	/**
	 * Called on the actor thread when a hero starts waiting for input.
	 */
	private static Hero lastReady;

	public static void onHeroReady( final Hero hero ){
		if (Net.isOnline()){
			//online every player keeps their own hero, the host tells the client about the new turn
			if (Net.isHost()) NetHost.onHeroReady( hero );
			final boolean changed = lastReady != hero;
			lastReady = hero;
			Game.runOnRenderThread(() -> {
				for (Hero h : Party.heroes){
					if (h != hero && h.sprite != null && !h.sprite.isMoving && h.sprite.looping()){
						h.sprite.idle();
					}
				}
				if (changed) GameScene.showTurnBanner( hero );
			});
			return;
		}
		lastReady = hero;
		Hero previous = Party.local();
		Party.setInputHero( hero );
		if (Party.isCoop()){
			Game.runOnRenderThread(() -> {
				//partners who are not walking anymore return to their idle animation
				for (Hero h : Party.heroes){
					if (h != hero && h.sprite != null && !h.sprite.isMoving && h.sprite.looping()){
						h.sprite.idle();
					}
				}
				if (previous != hero) GameScene.onHeroSwitch( hero );
			});
		}
	}

	/**
	 * Coop: messages which come from a hero's own turn get a highlighted player prefix (3.10).
	 */
	public static String logPrefix( String text ){
		if (!Party.isCoop() || text == null || text.isEmpty() || text.equals(GLog.NEW_LINE)) return text;
		String marker = "";
		for (String m : new String[]{GLog.POSITIVE, GLog.NEGATIVE, GLog.WARNING, GLog.HIGHLIGHT}){
			if (text.startsWith(m)){
				marker = m;
				text = text.substring(m.length());
				break;
			}
		}
		//messages about the game itself (connection etc.) belong to nobody
		if (text.startsWith(NO_PREFIX)) return marker + text.substring(NO_PREFIX.length());
		Hero hero = logHero(text);
		return hero == null ? marker + text : marker + logName(hero) + ": " + text;
	}

	//marks a log message which gets no player prefix
	public static final String NO_PREFIX = "\u0002";

	public static String systemLog( String text ){
		return NO_PREFIX + text;
	}

	private static final Pattern YOU_EN = Pattern.compile("\\b(you|your|yours|yourself)\\b", Pattern.CASE_INSENSITIVE);
	private static final Pattern YOU_DE = Pattern.compile("(?<![\\p{L}])(du|dich|dir|dein|deine|deinen|deinem|deiner|deines)(?![\\p{L}])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

	//true if the message speaks to the player ("you"), it then needs to say which player is meant
	static boolean mentionsYou( String text ){
		String lang = Messages.lang().code();
		if (lang.equals("de")) return YOU_DE.matcher(text).find();
		return YOU_EN.matcher(text).find();
	}

	//a hero the following log messages are about, whoever acts (e.g. a level up from a fight both took part in)
	private static Hero speaker;

	//sets the speaker and returns the previous one, to be set again afterwards
	public static Hero speaker( Hero hero ){
		Hero previous = speaker;
		speaker = hero;
		return previous;
	}

	//the hero a log message is about: the acting hero, or for "you" messages the hero they are aimed at
	private static Hero logHero( String text ){
		if (speaker != null && Party.heroes.contains( speaker )) return speaker;
		boolean you = mentionsYou(text);
		//names a player and doesn't speak to anyone, e.g. "P2 is back on their feet!"
		if (!you && text.indexOf(LOG_TAG) >= 0) return null;
		//the client doesn't run the game: its own messages are about its own hero
		if (Net.isClient()) return you ? Party.viewer() : null;

		if (Actor.onActorThread()){
			//the actor whose act() runs, also after spendAndNext() (e.g. "you picked up ...")
			Actor actor = Actor.actingActor();
			if (actor instanceof Hero) return (Hero) actor;
			if (!you) return null;
			if (actor instanceof Buff && ((Buff) actor).target instanceof Hero) return (Hero) ((Buff) actor).target;
			if (actor instanceof Mob && ((Mob) actor).coopEnemy() instanceof Hero) return (Hero) ((Mob) actor).coopEnemy();
			return null;
		}

		//render thread: an input being applied (the partner's on the host) or the hero whose turn it is
		Hero target = PlayerPrompts.target();
		if (target != null) return target;
		if (Actor.currentActor() instanceof Hero) return (Hero) Actor.currentActor();
		return you ? Party.local() : null;
	}

	//called on the actor thread when the partner's turn cut off a hero's walk or action: the pause sign
	//lights up on the device of the player that hero belongs to
	public static void showPaused( Hero hero ){
		if (Net.isHost() && Party.isRemote(hero)){
			NetSession.send(NetSession.message("paused"));
		} else {
			Game.runOnRenderThread(GameScene::flashPause);
		}
	}

	/**
	 * Important news everybody has to notice, e.g. the partner joined: a banner on any screen, a sound
	 * and a vibration.
	 */
	public static void announce( String text, int color ){
		//in the background NetSession already notified, the game only gets here when it runs again
		Sample.INSTANCE.play( Assets.Sounds.LEVELUP );
		Game.vibrate( 300 );
		banner( text, color, 3f );
	}

	//a short message in the upper part of any screen
	public static void banner( String text, int color, float time ){
		Game.runOnRenderThread(() -> {
			if (!(ShatteredPixelDungeon.scene() instanceof PixelScene)) return;
			TurnBanner b = new TurnBanner( text, color, time );
			b.camera = PixelScene.uiCamera;
			b.setPos( (PixelScene.uiCamera.width - b.width()) / 2f, PixelScene.uiCamera.height / 5f );
			PixelScene.align( b );
			ShatteredPixelDungeon.scene().addToFront( b );
		});
	}

	//online the inventory can be looked at while the partner has their turn, items only show their info
	public static boolean inventoryViewOnly(){
		return Net.isOnline() && Party.inRun() && !Party.local().ready && !Party.allDowned();
	}

}
