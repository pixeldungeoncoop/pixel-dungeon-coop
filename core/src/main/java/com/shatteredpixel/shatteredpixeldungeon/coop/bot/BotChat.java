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
package com.shatteredpixel.shatteredpixeldungeon.coop.bot;

import com.shatteredpixel.shatteredpixeldungeon.coop.net.Net;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetChat;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;

import java.util.HashMap;
import java.util.Map;

/**
 * The few things the bot says in the chat. Every message has its own pause, so that it stays quiet most of the time.
 */
class BotChat {

	//turns until the same message may come again
	private static final int PAUSE = 150;
	//and between any two messages
	private static final int GAP = 8;

	private final Map<String, Float> said = new HashMap<>();
	private float now = 0, last = -GAP;

	//when it last rested to recover, so that every longer rest is announced once
	private float rested = -100;
	private boolean started = false, wasDowned = false, wasRevived = false;
	private int depth, explored = -1, boss = -1, level;

	/** says a message which fits what the bot sees and is about to do, if there is one */
	void look( BotSight s, String doing, boolean idle, boolean recovers ){
		//the time of the run, a loaded game may start earlier
		if (s.turns < now){
			said.clear();
			last = -GAP;
			rested = -100;
		}
		now = s.turns;
		boolean rests = recovers && now > rested + 20;
		if (recovers) rested = now;
		if (!started){
			started = true;
			depth = s.depth;
			level = s.me.lvl;
			say( "hello" );
			return;
		}
		double health = s.me.hp / (double) Math.max( 1, s.me.ht );
		BotSight.EnemyInfo leader = null;
		for (BotSight.EnemyInfo e : s.enemies) if (e.boss && e.seen) leader = e;

		//(the bot can't act while it is knocked down, so it is asked again only after it was helped up)
		if (wasRevived){
			wasRevived = false;
			say( "thanks" );
		} else if (doing.equals( "help" ) || s.partner.downed){
			say( "help" );
		} else if (leader != null && boss != s.depth){
			boss = s.depth;
			sayNow( "boss", leader.name );
		} else if (health < 0.3 && !s.enemies.isEmpty()){
			say( "hurt" );
		} else if (s.enemies.size() >= 4){
			say( "many" );
		} else if (doing.equals( "give" ) && s.distance( s.me.pos, s.partner.pos ) <= 1){
			say( "gift" );
		} else if (rests){
			sayNow( "rests", (int) Math.ceil( 100 * health ) );
		} else if (s.me.hunger >= 300 && s.me.food == 0){
			say( "hungry" );
		} else if (s.me.lvl > level){
			level = s.me.lvl;
			say( "level", level );
		} else if (idle && s.exit >= 0 && explored != s.depth && s.enemies.isEmpty() && s.depth == depth){
			explored = s.depth;
			say( "explored" );
		}
		depth = s.depth;
	}

	/** every frame: being knocked down and helped up again happens outside of the bot's turns */
	void downed( boolean downed ){
		if (wasDowned && !downed) wasRevived = true;
		wasDowned = downed;
	}

	void say( String key, Object... args ){
		Float before = said.get( key );
		if (before != null && now < before + PAUSE || now < last + GAP) return;
		sayNow( key, args );
	}

	/** the player has pointed at something: always answered */
	void answer( String key, Object... args ){
		sayNow( key, args );
	}

	private void sayNow( String key, Object... args ){
		said.put( key, now );
		last = now;
		String text = Messages.get( BotChat.class, key, args );
		Net.debug( "bot says " + key + ": " + text );
		NetChat.received( text, 1 - Net.localHeroIndex );
	}
}
