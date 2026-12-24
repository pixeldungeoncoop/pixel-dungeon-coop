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

import com.shatteredpixel.shatteredpixeldungeon.coop.net.PlayerPrompts;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.Net;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;

import java.util.ArrayList;

/**
 * The group of heroes in a run. A solo run is a party of one hero.
 * Index 0 is player 1, index 1 is player 2 (coop only).
 */
public class Party {

	public static final int MAX_HEROES = 2;

	public static final ArrayList<Hero> heroes = new ArrayList<>();

	//the hero whose turn is currently being processed (or who acted last)
	private static Hero acting;

	//the hero who most recently started waiting for input, the UI and camera show this hero
	private static Hero inputHero;

	//the hero who triggered the current level transition, the others are placed next to them
	public static Hero transitionLeader;

	public interface HeroCheck {
		boolean check( Hero h );
	}

	public static void reset(){
		heroes.clear();
		acting = null;
		inputHero = null;
		transitionLeader = null;
		CoopState.reset();
		EarlyChoice.reset();
	}

	public static void add( Hero hero ){
		if (!heroes.contains(hero)) heroes.add(hero);
	}

	//true while a run is loaded (in game or in the rankings)
	public static boolean inRun(){
		return !heroes.isEmpty();
	}

	public static boolean isCoop(){
		return heroes.size() > 1;
	}

	public static int size(){
		return heroes.size();
	}

	public static Hero get( int index ){
		return index >= 0 && index < heroes.size() ? heroes.get(index) : null;
	}

	public static Hero first(){
		return heroes.isEmpty() ? null : heroes.get(0);
	}

	public static int indexOf( Hero hero ){
		return heroes.indexOf(hero);
	}

	public static boolean isHero( Object o ){
		return o instanceof Hero && heroes.contains(o);
	}

	public static Hero acting(){
		if (acting != null && heroes.contains(acting)) return acting;
		return first();
	}

	public static void setActing( Hero hero ){
		acting = hero;
	}

	public static void setInputHero( Hero hero ){
		inputHero = hero;
	}

	//the hero controlled on this device. In hot-seat mode this is the hero waiting for input.
	public static Hero local(){
		if (Net.isOnline()){
			//on the host, logic which runs for the remote player works with their hero (like hot-seat)
			Hero remote = PlayerPrompts.target();
			if (remote != null && heroes.contains(remote)) return remote;
			if (Net.localHeroIndex < heroes.size()) return heroes.get(Net.localHeroIndex);
		}
		if (inputHero != null && heroes.contains(inputHero)) return inputHero;
		return acting();
	}

	//the hero shown on this device (camera). Online always the own hero, even while the
	//logic works for the partner and local() returns their hero
	public static Hero viewer(){
		if (Net.isOnline() && Net.localHeroIndex < heroes.size()) return heroes.get(Net.localHeroIndex);
		return local();
	}

	//online: true if this hero is controlled by the player on the other device
	public static boolean isRemote( Hero hero ){
		return Net.isHost() && hero != null && indexOf(hero) != Net.localHeroIndex;
	}

	//true if the player on this device can choose an action: it is their turn, or both heroes have it at the same time
	public static boolean canAct(){
		Hero hero = local();
		return hero != null && (hero.ready || EarlyChoice.open( hero ));
	}

	public static Hero partnerOf( Hero hero ){
		for (Hero h : heroes){
			if (h != hero) return h;
		}
		return null;
	}

	public static Hero leader(){
		if (transitionLeader != null && heroes.contains(transitionLeader)) return transitionLeader;
		return acting();
	}

	public static boolean isStanding( Hero h ){
		return h != null && h.isAlive() && !h.isDowned();
	}

	//interrupts every hero, e.g. when something dangerous happens
	public static void interruptAll(){
		for (Hero h : heroes){
			h.interrupt();
		}
	}

	public static boolean anyHero( HeroCheck check ){
		for (Hero h : heroes){
			if (check.check(h)) return true;
		}
		return false;
	}

	public static boolean allHeroes( HeroCheck check ){
		for (Hero h : heroes){
			if (!check.check(h)) return false;
		}
		return !heroes.isEmpty();
	}

	//helpful effects of an item reach the user and, in coop, the partner who is on their feet
	public static ArrayList<Hero> withPartner( Hero user ){
		ArrayList<Hero> result = standing();
		result.remove( user );
		result.add( 0, user );
		return result;
	}

	public static ArrayList<Hero> standing(){
		ArrayList<Hero> result = new ArrayList<>();
		for (Hero h : heroes){
			if (isStanding(h)) result.add(h);
		}
		return result;
	}

	public static boolean anyDowned(){
		for (Hero h : heroes){
			if (h.isDowned()) return true;
		}
		return false;
	}

	//true if no hero is able to act anymore. This ends the game.
	public static boolean allDowned(){
		for (Hero h : heroes){
			if (h.isAlive()) return false;
		}
		return true;
	}

	//nearest standing hero to a cell, by path-independent distance
	public static Hero nearest( int pos ){
		Hero result = null;
		int dist = Integer.MAX_VALUE;
		for (Hero h : heroes){
			if (!isStanding(h)) continue;
			int d = Dungeon.level != null ? Dungeon.level.distance(pos, h.pos) : 0;
			if (d < dist){
				dist = d;
				result = h;
			}
		}
		return result;
	}

	//nearest standing hero, falling back to the first hero, never null if a run is active
	public static Hero nearestOrFirst( int pos ){
		Hero h = nearest(pos);
		return h != null ? h : first();
	}

	public static Hero heroAt( int pos ){
		for (Hero h : heroes){
			if (h.pos == pos) return h;
		}
		return null;
	}

	public static Hero byId( int id ){
		for (Hero h : heroes){
			if (h.id() == id) return h;
		}
		return null;
	}

	//returns the hero who owns an item (inventory or equipped), or null
	public static Hero ownerOf( Item item ){
		if (item == null) return null;
		for (Hero h : heroes){
			if (h.belongings == null) continue;
			//direct iteration, so that items hidden by lost inventory are still found
			for (Item i : h.belongings){
				if (i == item) return h;
			}
		}
		return null;
	}

	/**
	 * Resolves the source of damage/effects to the hero who caused it, or null.
	 */
	public static Hero sourceHero( Object src ){
		return CoopState.sourceHero(src);
	}

	//if a level is sealed or similar, positions which are adjacent are preferred
	public static boolean isAdjacentTo( Hero a, Hero b ){
		return a != null && b != null && Dungeon.level.adjacent(a.pos, b.pos);
	}

	//standing distance check, used e.g. for stairs
	public static boolean partnerWithin( Hero hero, int cell, int dist ){
		for (Hero h : heroes){
			if (h == hero) continue;
			if (Dungeon.level.distance(h.pos, cell) > dist) return false;
		}
		return true;
	}
}
