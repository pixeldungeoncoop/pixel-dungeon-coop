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

import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.Net;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetClient;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetHost;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.PlayerPrompts;
import com.shatteredpixel.shatteredpixeldungeon.scenes.CellSelector;
import com.watabou.utils.Bundle;

import java.util.HashMap;

/**
 * Online: when both heroes have their turn at the same time, both players choose independently of each other. The
 * game itself still asks one hero after the other. What the player of the second one chooses meanwhile is kept
 * here and carried out as soon as the game asks for it. Until then the choice can be replaced.
 *
 * Everything here runs on the render thread of the host, the client only knows what the host tells it.
 */
public class EarlyChoice {

	private static final float SAME_TIME = 0.01f;

	private static class Choice {
		Bundle intent;
		int depth, branch;
	}

	private static final HashMap<Hero, Choice> choices = new HashMap<>();
	//when a hero last made a choice while the other one had their turn at the same time
	private static final HashMap<Hero, Float> chosenAt = new HashMap<>();

	public static void reset(){
		choices.clear();
		chosenAt.clear();
	}

	private static float now(){
		return Statistics.duration + Actor.now();
	}

	//the hero the game asks right now, if it really waits
	private static Hero asked(){
		Actor a = Actor.currentActor();
		return a instanceof Hero && ((Hero) a).ready && Actor.threadWaiting() ? (Hero) a : null;
	}

	private static boolean sameTime( Hero a, Hero b ){
		return Math.abs( a.cooldown() - b.cooldown() ) < SAME_TIME;
	}

	/** true if this hero isn't asked yet, but has its turn at the same time as the one who is */
	public static boolean open( Hero hero ){
		if (hero == null || !Party.isCoop()) return false;
		if (Net.isClient()) return NetClient.mayChooseEarly( hero );
		if (!Net.isHost() || NetHost.bot) return false;
		Hero asked = asked();
		return asked != null && asked != hero && Party.isStanding( hero ) && Party.isStanding( asked )
				&& hero.paralysed == 0 && sameTime( hero, asked );
	}

	//the hero who may choose early, for the client. -1 if there is none
	public static int openIndex(){
		for (int i = 0; i < Party.size(); i++) if (open( Party.get( i ) )) return i;
		return -1;
	}

	/** true if this hero has already chosen what to do, while the game still waits for the other one */
	public static boolean chosen( Hero hero ){
		if (hero == null || !Party.isCoop()) return false;
		if (Net.isClient()) return NetClient.chosen( Party.indexOf( hero ) );
		if (!Net.isHost() || NetHost.bot) return false;
		Hero asked = asked();
		if (asked == null || asked == hero || !Party.isStanding( hero )) return false;
		Float at = chosenAt.get( hero );
		if (at != null && Math.abs( at - now() ) < SAME_TIME) return true;
		return sameTime( hero, asked ) && (choices.containsKey( hero ) || hero.curAction != null || hero.resting);
	}

	//the choice of a hero who is asked right now, or whose planned way was set
	static void made( Hero hero ){
		Hero partner = Party.partnerOf( hero );
		if (Net.isHost() && !NetHost.bot && Party.isStanding( partner ) && sameTime( hero, partner )) chosenAt.put( hero, now() );
	}

	//a goal on the map replaces what was chosen before (CoopRules.planAhead), the own cell only takes it back
	static void planned( Hero hero, int cell ){
		choices.remove( hero );
		if (cell == hero.pos) chosenAt.remove( hero );
		else if (open( hero )) made( hero );
	}

	/** host: keeps the choice until the game asks this hero */
	public static void choose( Hero hero, Bundle intent ){
		int cell = intent.getInt( CoopInput.CELL );
		if (CoopInput.T_CELL.equals( intent.getString( CoopInput.TYPE ) ) && cell != hero.pos){
			planned( hero, cell );
			CoopRules.planAhead( hero, cell );
			return;
		}
		hero.curAction = null;
		hero.resting = false;
		if (!CoopInput.T_RESUME.equals( intent.getString( CoopInput.TYPE ) )) hero.lastAction = null;
		Choice c = new Choice();
		c.intent = intent;
		c.depth = Dungeon.depth;
		c.branch = Dungeon.branch;
		choices.put( hero, c );
		made( hero );
		Net.debug( "hero " + Party.indexOf( hero ) + " chooses early: " + intent );
	}

	/** host, every frame: carries out the choice of the hero the game asks now */
	public static void update(){
		if (choices.isEmpty()) return;
		Hero asked = asked();
		for (Hero hero : choices.keySet().toArray( new Hero[0] )){
			Choice c = choices.get( hero );
			if (!Party.heroes.contains( hero ) || !Party.isStanding( hero ) || c.depth != Dungeon.depth || c.branch != Dungeon.branch){
				choices.remove( hero );
			} else if (hero == asked){
				choices.remove( hero );
				boolean remote = Party.isRemote( hero );
				if (remote) PlayerPrompts.beginIntent( hero );
				try {
					CoopInput.apply( hero, c.intent );
				} finally {
					if (remote) PlayerPrompts.endIntent();
				}
				NetHost.markDirty();
			}
		}
	}

	//the target which was chosen together with an item, while that item is used. -1 if there is none
	private static int target = -1;

	static void target( int cell ){
		target = cell;
	}

	/** answers the item's question for a target, if the player has already chosen it */
	public static boolean answer( CellSelector.Listener listener ){
		if (target < 0) return false;
		int cell = target;
		target = -1;
		listener.onSelect( cell );
		return true;
	}
}
