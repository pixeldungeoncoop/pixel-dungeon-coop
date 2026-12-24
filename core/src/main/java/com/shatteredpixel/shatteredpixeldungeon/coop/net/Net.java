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
package com.shatteredpixel.shatteredpixeldungeon.coop.net;

import com.shatteredpixel.shatteredpixeldungeon.scenes.TitleScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.WelcomeScene;
import com.shatteredpixel.shatteredpixeldungeon.coop.SaveTransfer;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndSaveTransfer;
import com.shatteredpixel.shatteredpixeldungeon.coop.DebugLog;
import com.shatteredpixel.shatteredpixeldungeon.coop.Party;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndMessage;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndNetJoin;
import com.watabou.noosa.Game;
import com.watabou.utils.Bundle;
import com.watabou.utils.DeviceCompat;

/**
 * State of the online coop session (Etappe 2).
 * The host runs the whole game, the client only displays it and sends intents (4.1).
 */
public class Net {

	public enum Mode {
		NONE,   //solo or hot-seat
		HOST,   //this device runs the game, a remote player controls a hero
		CLIENT  //this device shows the host's game and controls one hero
	}

	public static Mode mode = Mode.NONE;

	//index of the hero controlled on this device
	public static int localHeroIndex = 0;

	public static final int DEFAULT_PORT = 47123;

	//diagnostic output for debug builds
	public static void debug( String text ){
		DebugLog.add(text);
		if (DeviceCompat.isDebug()) System.err.println("[COOP] " + text);
	}

	//true while the game waits for the player on the other device
	public static boolean partnerTurn(){
		if (isClient()){
			int turn = NetClient.currentTurn();
			return turn >= 0 && turn != localHeroIndex;
		} else if (isHost()){
			Actor cur = Actor.currentActor();
			return cur instanceof Hero && Party.isRemote((Hero) cur) && ((Hero) cur).ready;
		}
		return false;
	}

	public static boolean isOnline(){
		return mode != Mode.NONE;
	}

	public static boolean isHost(){
		return mode == Mode.HOST;
	}

	public static boolean isClient(){
		return mode == Mode.CLIENT;
	}

	private static boolean screenKeptOn = false;

	//called every frame on the render thread
	public static void update(){
		//the display stays on while an online game is running (8.3)
		boolean online = isOnline() && !NetHost.bot;
		if (screenKeptOn != online){
			screenKeptOn = online;
			Game.platform.setKeepScreenOn(screenKeptOn);
			//and the game keeps running in the background, e.g. while an answer is sent through a messenger
			Game.platform.setOnlineSession(screenKeptOn, Messages.get(Net.class, "service_title"),
					Messages.get(Net.class, isHost() ? "service_host" : "service_client"));
		}
		routeIncoming();
		if (mode == Mode.NONE) return;
		NetSession.update();
		if (mode == Mode.HOST) NetHost.update();
		if (mode == Mode.CLIENT) NetClient.update();
	}

	/**
	 * Invites and answers opened with this app. An answer only means something while hosting,
	 * an invite only outside of a game. Everything else is explained instead of silently dropped.
	 */
	private static void routeIncoming(){
		String text = CoopInvite.peekIncoming();
		if (text == null || !(ShatteredPixelDungeon.scene() instanceof PixelScene)) return;
		//opened from a messenger while the game wasn't running: the first scene only leads to the title screen,
		//which would close the window and end the connection again
		if (ShatteredPixelDungeon.scene() instanceof WelcomeScene || Game.switchingScene()) return;
		boolean inGame = ShatteredPixelDungeon.scene() instanceof GameScene;
		if (SaveTransfer.isExport(text)){
			//only on the title screen and not online, a running game must not be replaced under the players.
			//It waits for the title screen: the game starts with WelcomeScene, whose windows vanish with it
			if (ShatteredPixelDungeon.scene() instanceof TitleScene && mode == Mode.NONE){
				CoopInvite.takeIncoming();
				WndSaveTransfer.askImport(text);
			} else if (mode != Mode.NONE){
				CoopInvite.takeIncoming();
				show(Messages.get(WndSaveTransfer.class, "not_online"), inGame);
			}
		} else if (CoopInvite.isAnswer(text)){
			CoopInvite.takeIncoming();
			//only a current answer while hosting does something, old ones are ignored without a word
			if (mode == Mode.HOST && NetHost.receiveAnswer(text)){
				show(Messages.get(NetHost.class, "answer_ok"), inGame);
			}
		} else if (CoopInvite.isInvite(text)){
			if (mode == Mode.HOST){
				CoopInvite.takeIncoming();
				show(Messages.get(Net.class, "invite_while_hosting"), inGame);
			} else if (!inGame){
				//in a game the invite waits until the player is back in the menu
				CoopInvite.takeIncoming();
				WndNetJoin.joinWith(text);
			}
		}
	}

	private static void show( String msg, boolean inGame ){
		if (inGame){
			GLog.i(msg);
		} else {
			ShatteredPixelDungeon.scene().addToFront(new WndMessage(msg));
		}
	}

	//ends any online game, e.g. when returning to the title screen
	public static void stopAll(){
		if (mode == Mode.HOST) NetHost.stop();
		else if (mode == Mode.CLIENT) NetClient.leave();
		mode = Mode.NONE;
	}
}
