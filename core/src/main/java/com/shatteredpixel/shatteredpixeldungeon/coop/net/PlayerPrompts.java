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

import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.coop.Party;
import com.shatteredpixel.shatteredpixeldungeon.scenes.CellSelector;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import com.watabou.noosa.Game;
import com.watabou.utils.Callback;

/**
 * Decides whether a prompt from the game logic is meant for the local or a remote player (4.2).
 *
 * A prompt is for a remote player if it is triggered while one of their intents is applied,
 * on the actor thread during their turn, or from a callback which was queued in one of these situations.
 */
public class PlayerPrompts {

	public static final PlayerPrompt LOCAL = new PlayerPrompt() {
		@Override
		public void selectCell( Hero who, CellSelector.Listener listener ) {
			GameScene.selectCellLocal( listener );
		}

		@Override
		public void selectItem( Hero who, WndBag.ItemSelector selector ) {
			GameScene.selectItemLocal( selector );
		}

		@Override
		public void show( Hero who, Window wnd ) {
			GameScene.showLocal( wnd );
		}
	};

	private static PlayerPrompt remote = LOCAL;

	public static PlayerPrompt remote(){
		return remote;
	}

	public static void setRemote( PlayerPrompt prompt ){
		remote = prompt != null ? prompt : LOCAL;
	}

	//the remote hero whose intent is being applied right now, if any
	private static Hero intentHero = null;
	//remote hero which was the context when a deferred callback was queued
	private static Hero callbackHero = null;

	public static void beginIntent( Hero hero ){
		intentHero = hero;
	}

	public static void endIntent(){
		intentHero = null;
	}

	//the remote hero a prompt is meant for, or null for the local player
	public static Hero target(){
		if (!Net.isHost()) return null;
		if (intentHero != null) return intentHero;
		if (callbackHero != null) return callbackHero;
		//actingActor, not currentActor: that is already cleared after spendAndNext()
		if (Actor.onActorThread() && Actor.actingActor() instanceof Hero
				&& Party.isRemote((Hero) Actor.actingActor())){
			return (Hero) Actor.actingActor();
		}
		return null;
	}

	public static boolean isRemoteTarget(){
		return target() != null;
	}

	//carries the prompt target over to callbacks which run later on the render thread
	public static void install(){
		Game.callbackWrapper = new Game.CallbackWrapper() {
			@Override
			public Callback wrap( final Callback c ) {
				final Hero context = target();
				if (context == null) return c;
				return new Callback() {
					@Override
					public void call() {
						Hero previous = callbackHero;
						callbackHero = context;
						try {
							c.call();
						} finally {
							callbackHero = previous;
						}
					}
				};
			}
		};
	}
}
