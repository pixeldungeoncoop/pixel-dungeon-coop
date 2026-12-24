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

import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Berserk;
import com.shatteredpixel.shatteredpixeldungeon.ui.ActionIndicator;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroSubClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Shopkeeper;
import com.shatteredpixel.shatteredpixeldungeon.coop.CoopInput;
import com.shatteredpixel.shatteredpixeldungeon.coop.CoopItems;
import com.shatteredpixel.shatteredpixeldungeon.coop.Party;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.Net;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.PlayerPrompt;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.PlayerPrompts;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.KingsCrown;
import com.shatteredpixel.shatteredpixeldungeon.items.TengusMask;
import com.shatteredpixel.shatteredpixeldungeon.scenes.CellSelector;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MagesStaff;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndOptions;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndTradeItem;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndUpgrade;
import com.watabou.input.KeyEvent;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import com.watabou.utils.Random;

import java.util.ArrayDeque;

/**
 * Player 2 is a bot on this device: it takes the place the remote player has in an online game (NetHost.startBot).
 * Its moves go through the same inputs, and what the game asks its hero (a target, an item, a window) comes here
 * instead of going over the network.
 */
public class BotPartner {

	private interface Question {
		void answer( Hero hero );
	}

	private static final ArrayDeque<Question> questions = new ArrayDeque<>();

	private static BotNet net;
	private static boolean loaded = false;

	private static BotBrain brain;
	private static BotChat chat;
	private static Hero hero;
	//the target of the wand, bow or missile which is being used, -1 if none
	private static int aim = -1;
	//a question on the way (e.g. whether to jump into a chasm) isn't agreed to
	private static boolean walking = false;
	//questions and moves since the time of the game went on: the bot must never hold up the game
	private static int busy = 0;
	private static float busySince = -1;
	private static final int TOO_MANY = 40;

	//the heroes the bot has learned to play, only these can be chosen for it
	public static final java.util.List<HeroClass> PLAYS = java.util.Arrays.asList( HeroClass.WARRIOR, HeroClass.MAGE );

	public static final PlayerPrompt PROMPT = new PlayerPrompt() {
		@Override
		public void selectCell( Hero who, final CellSelector.Listener listener ) {
			ask( h -> {
				int cell = aim != -1 ? aim : nearestEnemy( h );
				aim = -1;
				listener.onSelect( cell );
			} );
		}

		@Override
		public void selectItem( Hero who, final WndBag.ItemSelector selector ) {
			ask( h -> selector.onSelect( pick( h, selector ) ) );
		}

		@Override
		public void show( Hero who, final Window wnd ) {
			//the window is never shown, it only exists to run its logic
			wnd.active = false;
			Camera.remove( wnd.camera );
			KeyEvent.removeKeyListener( wnd );
			ask( h -> answer( h, wnd ) );
		}
	};

	private static void ask( Question q ){
		synchronized (questions){
			questions.add( q );
		}
	}

	/** a new game with the bot, or none anymore */
	public static void reset(){
		synchronized (questions){
			questions.clear();
		}
		brain = null;
		hero = null;
		aim = -1;
	}

	/** every frame on the render thread, while the game is shown */
	public static void update(){
		Hero h = Party.get( 1 - Net.localHeroIndex );
		if (h == null || Dungeon.level == null) return;
		if (h != hero){
			//a new or loaded game
			reset();
			hero = h;
			brain = new BotBrain( true );
			chat = new BotChat();
			if (!loaded){
				net = BotNet.load( BotBrain.FEATURES, BotBrain.OPTIONS.length );
				loaded = true;
			}
		}

		chat.downed( h.isDowned() );

		Question q;
		synchronized (questions){
			q = questions.poll();
		}
		float now = Statistics.duration + Actor.now();
		if (now != busySince){
			busySince = now;
			busy = 0;
		}
		if (q != null){
			//(questions which lead to each other without an end are dropped)
			if (++busy <= TOO_MANY) as( h, () -> q.answer( h ) );
			return;
		}
		if (Actor.currentActor() != h || !h.ready || !Actor.threadWaiting() || !h.isAlive() || h.isDowned()) return;

		as( h, () -> {
			if (++busy > TOO_MANY){
				Net.debug( "bot at " + h.pos + ": gives up its turn" );
				CoopInput.rest( false );
				return;
			}
			spendTalents( h );
			BotSight.withPerson = true;
			BotSight sight = new BotSight( h );
			String[] move = brain.think( sight, net );
			if (brain.rolledFor != null){
				String thing = brain.rolledFor;
				Net.debug( "bot rolled " + (brain.won ? "mine: " : "yours: ") + thing );
				chat.say( brain.won ? "mine" : "yours", thing );
			}
			chat.look( sight, move[0], brain.idle, brain.recovers );
			Net.debug( "bot at " + h.pos + ": " + move[0] + " -> " + move[1] + sight.dangers() );
			play( h, move[1] );
		} );
	}

	//what happens in here is done by the bot's hero, not by the player on this device
	private static void as( Hero h, Runnable action ){
		PlayerPrompts.beginIntent( h );
		try {
			action.run();
		} finally {
			PlayerPrompts.endIntent();
		}
	}

	/** actor thread: enemies in sight, the player is knocked down or calls. A long walk of the bot then stops */
	public static boolean alert(){
		BotBrain b = brain;
		if (b != null && (b.called != -1 || b.prey != -1) || Party.anyDowned()) return true;
		for (Mob m : Dungeon.level.mobs.toArray( new Mob[0] )){
			if (m.alignment == Char.Alignment.ENEMY && m.isAlive() && Dungeon.level.heroFOV[m.pos]) return true;
		}
		return false;
	}

	/** actor thread: an enemy who is after the heroes is in the bot's sight. The player's long walk then stops now and
	 * then, else the bot would fight on for many turns before they can do something */
	public static boolean fights(){
		Hero h = hero;
		if (h == null || h.isDowned() || h.fieldOfView == null || h.fieldOfView.length != Dungeon.level.length()) return false;
		for (Mob m : Dungeon.level.mobs.toArray( new Mob[0] )){
			if (m.alignment == Char.Alignment.ENEMY && m.isAlive() && m.state == m.HUNTING && h.fieldOfView[m.pos]) return true;
		}
		return false;
	}

	/** the player on this device has pointed at a cell, a hint what to do: attack the enemy there, fetch or open what
	 * lies there, come there, or stay where the bot is */
	public static void pinged( int cell ){
		if (brain == null || hero == null || hero.isDowned()) return;
		Char ch = Actor.findChar( cell );
		if (ch instanceof Mob && ch.alignment == Char.Alignment.ENEMY && Dungeon.level.heroFOV[cell]){
			brain.called = -1;
			brain.prey = ch.id();
			chat.answer( "attack", ch.name() );
			return;
		}
		brain.prey = -1;
		brain.called = cell;
		if (cell == hero.pos) chat.answer( "stay" );
		else if (Dungeon.level.heaps.get( cell ) != null && Dungeon.level.heaps.get( cell ).seen) chat.answer( "fetch" );
		else chat.answer( "coming" );
	}

	private static void play( Hero h, String move ){
		String[] a = move.split( " " );
		aim = -1;
		walking = a[0].equals( "cell" );
		Item item;
		switch (a[0]){
			case "cell":
				CoopInput.cell( Integer.parseInt( a[1] ) );
				break;
			case "search":
				CoopInput.search();
				break;
			case "item":
				item = CoopInput.findItem( h, Integer.parseInt( a[1] ) );
				if (item != null) CoopInput.item( item, a[2] );
				break;
			case "aim":
				item = CoopInput.findItem( h, Integer.parseInt( a[1] ) );
				aim = Integer.parseInt( a[3] );
				if (item != null) CoopInput.item( item, a[2] );
				break;
			case "give":
				item = CoopInput.findItem( h, Integer.parseInt( a[1] ) );
				if (item != null) CoopItems.give( h, item, 1 );
				break;
			case "sell":
				item = CoopInput.findItem( h, Integer.parseInt( a[1] ) );
				Shopkeeper keeper = BotSight.keeper();
				if (item != null && keeper != null && Dungeon.level.adjacent( keeper.pos, h.pos ) && Shopkeeper.canSell( item )){
					WndTradeItem.sell( item, keeper );
				}
				break;
			case "rage":
				//takes no turn
				if (ActionIndicator.actionOf( h ) instanceof Berserk) CoopInput.action( ActionIndicator.actionOf( h ) );
				break;
			case "wear":
				item = CoopInput.findItem( h, Integer.parseInt( a[1] ) );
				if (item instanceof TengusMask){
					((TengusMask) item).choose( h, subclass( h ) );
				} else if (item instanceof KingsCrown && h.belongings.armor != null){
					((KingsCrown) item).upgradeArmor( h, h.belongings.armor, Random.oneOf( h.heroClass.armorAbilities() ) );
				}
				break;
			default:
				CoopInput.rest( false );
		}
	}

	//the berserker's rage makes hits stronger by itself, the gladiator's combos would have to be used.
	//The battlemage's staff charges with every hit
	private static HeroSubClass subclass( Hero hero ){
		return hero.heroClass == HeroClass.WARRIOR ? HeroSubClass.BERSERKER
				: hero.heroClass == HeroClass.MAGE ? HeroSubClass.BATTLEMAGE : Random.oneOf( hero.heroClass.subClasses() );
	}

	//talents take no turn: the points go to the first talents which have room for them
	private static void spendTalents( Hero h ){
		for (int i = 0; i < h.talents.size(); i++){
			for (Talent talent : h.talents.get( i ).keySet()){
				while (h.talentPointsAvailable( i + 1 ) > 0 && h.pointsInTalent( talent ) < talent.maxPoints()){
					int before = h.pointsInTalent( talent );
					CoopInput.talent( h, talent );
					if (h.pointsInTalent( talent ) == before) return;
				}
			}
		}
	}

	//a target nobody planned (e.g. of an unknown scroll): the nearest enemy, else the hero's own cell
	private static int nearestEnemy( Hero h ){
		int cell = h.pos;
		for (Mob m : Dungeon.level.mobs){
			if (m.alignment == Char.Alignment.ENEMY && h.fieldOfView != null && h.fieldOfView[m.pos] && (cell == h.pos
					|| Dungeon.level.distance( h.pos, m.pos ) < Dungeon.level.distance( h.pos, cell ))) cell = m.pos;
		}
		return cell;
	}

	//upgrades and the like are worth most on what is worn
	private static Item pick( Hero h, WndBag.ItemSelector selector ){
		//the mage's staff is worth more than anything else
		if (h.belongings.weapon instanceof MagesStaff && selector.itemSelectable( h.belongings.weapon )) return h.belongings.weapon;
		if (h.belongings.armor != null && selector.itemSelectable( h.belongings.armor )) return h.belongings.armor;
		if (h.belongings.weapon != null && selector.itemSelectable( h.belongings.weapon )) return h.belongings.weapon;
		for (Item item : h.belongings){
			if (selector.itemSelectable( item )) return item;
		}
		return null;
	}

	private static void answer( Hero h, Window wnd ){
		if (wnd.isDestroyed()) return;
		if (wnd instanceof WndBag && ((WndBag) wnd).getSelector() != null){
			WndBag.ItemSelector selector = ((WndBag) wnd).getSelector();
			wnd.destroy();
			selector.onSelect( pick( h, selector ) );
		} else if (wnd instanceof WndUpgrade){
			((WndUpgrade) wnd).confirm();
		} else if (wnd instanceof WndOptions && !walking){
			((WndOptions) wnd).choose( 0 );
		} else {
			wnd.onBackPressed();
		}
		//(e.g. a window which insists on an answer)
		if (!wnd.isDestroyed()) wnd.destroy();
	}
}
