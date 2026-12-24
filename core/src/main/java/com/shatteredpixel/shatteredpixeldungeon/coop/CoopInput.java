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

import com.shatteredpixel.shatteredpixeldungeon.ui.ActionIndicator;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.QuickSlot;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.HoldFast;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.Net;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetClient;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.CellSelector;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndWait;
import com.watabou.utils.Bundle;

/**
 * All player input which changes the game goes through here.
 * Locally (solo and hot-seat) it is applied directly to the controlled hero.
 * On an online client it is sent to the host as an intent, which applies it to that player's hero (4.1).
 */
public class CoopInput {

	public static final String TYPE     = "type";
	public static final String CELL     = "cell";
	public static final String ITEM     = "item";
	public static final String ACTION   = "action";
	public static final String FULL     = "full";
	public static final String TURNS    = "turns";
	public static final String TALENT   = "talent";
	public static final String SLOT     = "slot";

	public static final String T_CELL       = "cell";
	public static final String T_ITEM       = "item";
	public static final String T_REST       = "rest";
	public static final String T_SEARCH     = "search";
	public static final String T_WAIT_PICK  = "wait_pickup";
	public static final String T_RESUME     = "resume";
	public static final String T_TALENT     = "talent";
	public static final String T_QUICKSLOT  = "quickslot";
	public static final String T_CANCEL     = "cancel";
	public static final String T_ACTION     = "action";
	public static final String T_PLAN       = "plan";
	public static final String T_BREW       = "brew";
	public static final String T_ENERGIZE   = "energize";

	public static final String BUFF = "buff";
	//the target chosen together with an item, and whether the choice was made before the game asked (EarlyChoice)
	public static final String TARGET = "target";
	public static final String EARLY = "early";

	//online: number of the intent and the turn it was made for (docs/networking.md, 2.5)
	public static final String IID  = "iid";
	public static final String TURN = "turn";

	private static Bundle intent( String type ){
		Bundle b = new Bundle();
		b.put( TYPE, type );
		return b;
	}

	//either sends the intent to the host or applies it to the local hero
	private static void submit( Bundle intent ){
		String type = intent.getString( TYPE );
		if (takesTurn( type ) && !T_BREW.equals( type ) && !T_ENERGIZE.equals( type )
				&& !Party.local().ready && EarlyChoice.open( Party.local() )){
			if (Net.isClient()) NetClient.submitEarly( intent );
			else EarlyChoice.choose( Party.local(), intent );
		} else if (Net.isClient()){
			//no further input until the host answers with a new state or rejects the intent
			NetClient.submitIntent( intent, takesTurn( intent.getString(TYPE) ) );
		} else {
			apply( Party.local(), intent );
		}
	}

	public static boolean takesTurn( String type ){
		return type != null && !T_TALENT.equals(type) && !T_QUICKSLOT.equals(type) && !T_CANCEL.equals(type)
				&& !T_PLAN.equals(type);
	}

	public static void action( ActionIndicator.Action action ){
		if (!(action instanceof Buff)) return;
		Bundle b = intent( T_ACTION );
		b.put( BUFF, action.getClass().getName() );
		submit( b );
	}

	/**
	 * Applies an intent from the other device. The host checks it first, so that a broken client
	 * can't do anything the player couldn't do with the normal interface (4.5).
	 */
	public static void applyRemote( Hero hero, Bundle intent ){
		String type = intent.getString( TYPE );
		if (type == null || takesTurn(type) && (!hero.ready || !hero.isAlive()) || !valid( hero, intent )) return;
		apply( hero, intent );
	}

	public static boolean valid( Hero hero, Bundle intent ){
		String type = intent.getString( TYPE );
		if (intent.contains( TARGET ) && (intent.getInt( TARGET ) < 0 || intent.getInt( TARGET ) >= Dungeon.level.length())) return false;
		if (T_ITEM.equals(type) && findItem( hero, intent.getInt( ITEM ) ) == null) return false;
		if ((T_CELL.equals(type) || T_PLAN.equals(type)) && (intent.getInt( CELL ) < 0 || intent.getInt( CELL ) >= Dungeon.level.length())) return false;
		return true;
	}

	//client only, see CoopAlchemy
	public static void brew( int[] ids, int slot, int toolkitId ){
		Bundle b = intent( T_BREW );
		b.put( "ids", ids );
		b.put( "slot", slot );
		b.put( "toolkit", toolkitId );
		submit( b );
	}

	public static void energize( int id, int quantity ){
		Bundle b = intent( T_ENERGIZE );
		b.put( ITEM, id );
		b.put( "quantity", quantity );
		submit( b );
	}

	public static void cell( int cell ){
		Bundle b = intent( T_CELL );
		b.put( CELL, cell );
		submit( b );
	}

	/**
	 * Online: a tap while the own hero can't act (the partner's turn, or the own walk is going on)
	 * sets the hero's next goal instead of only stopping it. A tap on the hero itself stops it.
	 * Returns false if the tap isn't meant for this.
	 */
	public static boolean planAhead( CellSelector.Listener listener, Integer cell ){
		if (!Net.isOnline() || !Party.inRun() || cell == null || cell < 0 || Dungeon.level == null
				|| cell >= Dungeon.level.length() || !GameScene.isDefaultListener( listener )
				|| GameScene.interfaceBlockingHero()) return false;
		Hero hero = Party.get( Net.localHeroIndex );
		if (hero == null || hero.ready || !hero.isAlive() || hero.isDowned()) return false;
		Bundle b = intent( T_PLAN );
		b.put( CELL, (int) cell );
		if (Net.isClient()){
			NetClient.submitIntent( b, false );
		} else {
			apply( hero, b );
		}
		return true;
	}

	public static void item( Item item, String action ){
		final Bundle b = intent( T_ITEM );
		b.put( ITEM, item.itemId() );
		if (action != null) b.put( ACTION, action );
		String does = action != null ? action : item.defaultAction();
		if (!Party.local().ready && EarlyChoice.open( Party.local() ) && (Item.AC_THROW.equals( does )
				|| item.usesTargeting && does != null && does.equals( item.defaultAction() ))){
			//the item is only used when the game asks this hero, its target is chosen right away
			class TargetListener extends CellSelector.Listener implements CellSelector.AnytimeListener {
				@Override
				public void onSelect( Integer cell ) {
					if (cell == null || !Party.canAct()) return;
					b.put( TARGET, (int) cell );
					submit( b );
				}

				@Override
				public String prompt() {
					return Messages.get( CoopInput.class, "target" );
				}
			}
			GameScene.selectCellLocal( new TargetListener() );
			return;
		}
		submit( b );
	}

	public static void rest( boolean full ){
		Bundle b = intent( T_REST );
		b.put( FULL, full );
		submit( b );
	}

	//waits for a number of turns the player chose (WndWait)
	public static void waitTurns( int turns ){
		Bundle b = intent( T_REST );
		b.put( TURNS, turns );
		submit( b );
	}

	public static void search(){
		submit( intent( T_SEARCH ) );
	}

	public static void waitOrPickup(){
		submit( intent( T_WAIT_PICK ) );
	}

	public static void resume(){
		submit( intent( T_RESUME ) );
	}

	public static void cancel(){
		submit( intent( T_CANCEL ) );
	}

	public static void talent( Hero hero, Talent talent ){
		Bundle b = intent( T_TALENT );
		b.put( TALENT, talent );
		if (Net.isClient()){
			//nothing changes here until the host has confirmed the point
			NetClient.requestTalent( b );
		} else {
			apply( hero, b );
		}
	}

	public static void quickslot( int slot, Item item ){
		Bundle b = intent( T_QUICKSLOT );
		b.put( SLOT, slot );
		b.put( ITEM, item == null ? -1 : item.itemId() );
		submit( b );
	}

	//finds an item of the hero by its id, including equipped items
	public static Item findItem( Hero hero, int id ){
		if (id < 0) return null;
		for (Item i : hero.belongings){
			if (i.itemId() == id) return i;
		}
		return null;
	}

	/**
	 * Applies an intent to a hero. Called for the local hero, and on the host for intents of a remote player.
	 */
	public static void apply( Hero hero, Bundle intent ){
		if (hero == null) return;
		Net.debug("apply " + intent + " to hero " + Party.indexOf(hero) + " ready=" + hero.ready);
		String type = intent.getString( TYPE );
		if (takesTurn( type )) EarlyChoice.made( hero );
		switch (type){
			case T_CELL:
				int cell = intent.getInt( CELL );
				boolean handled = hero.handle( cell );
				Net.debug("hero " + Party.indexOf(hero) + " at " + hero.pos + " -> cell " + cell + " (terrain "
						+ (Dungeon.level != null && cell >= 0 && cell < Dungeon.level.length() ? Dungeon.level.map[cell] : -1)
						+ "): " + (hero.curAction == null ? "no action" : hero.curAction.getClass().getSimpleName()));
				if (handled && Party.isCoop() && hero.coopInputFails()){
					hero.curAction = null;
					handled = false;
				}
				if (handled) {
					//shared timeline: with equal time the partner chooses before this input is carried out,
					//until then this hero isn't the one waiting for input anymore
					hero.busy();
					hero.next();
				}
				break;
			case T_ITEM:
				Item item = findItem( hero, intent.getInt( ITEM ) );
				if (item != null){
					EarlyChoice.target( intent.contains( TARGET ) ? intent.getInt( TARGET ) : -1 );
					try {
						if (intent.contains( ACTION )){
							item.execute( hero, intent.getString( ACTION ) );
						} else {
							item.execute( hero );
						}
					} finally {
						EarlyChoice.target( -1 );
					}
				}
				break;
			case T_BREW:
				CoopAlchemy.brew( hero, intent.getIntArray( "ids" ), intent.getInt( "slot" ), intent.getInt( "toolkit" ) );
				break;
			case T_ENERGIZE:
				CoopAlchemy.energize( hero, intent.getInt( ITEM ), intent.getInt( "quantity" ) );
				break;
			case T_REST:
				int turns = intent.getInt( TURNS );
				if (turns > 0)  hero.waitTurns( Math.min( turns, WndWait.MAX ) );
				else            hero.rest( intent.getBoolean( FULL ) );
				break;
			case T_SEARCH:
				hero.search( true );
				break;
			case T_WAIT_PICK:
				hero.waitOrPickup = true;
				if ((Dungeon.level.heaps.get(hero.pos) != null || hero.canSelfTrample())
						&& hero.handle(hero.pos)){
					//trigger hold fast and patient strike here, even if the hero didn't specifically wait
					if (hero.hasTalent(Talent.HOLD_FAST)){
						Buff.affect(hero, HoldFast.class).pos = hero.pos;
					}
					if (hero.hasTalent(Talent.PATIENT_STRIKE)){
						Buff.affect(hero, Talent.PatientStrikeTracker.class).pos = hero.pos;
					}
					hero.next();
				} else {
					hero.rest(false);
				}
				break;
			case T_RESUME:
				if (hero.lastAction != null) hero.busy();
				hero.resume();
				break;
			case T_CANCEL:
				hero.curAction = null;
				hero.resting = false;
				break;
			case T_PLAN:
				EarlyChoice.planned( hero, intent.getInt( CELL ) );
				CoopRules.planAhead( hero, intent.getInt( CELL ) );
				break;
			case T_ACTION:
				String cls = intent.getString( BUFF );
				for (Buff buff : hero.buffs()){
					if (buff instanceof ActionIndicator.Action && buff.getClass().getName().equals(cls)){
						((ActionIndicator.Action) buff).doAction();
						break;
					}
				}
				break;
			case T_TALENT:
				Talent talent = intent.getEnum( TALENT, Talent.class );
				if (talent != null && hero.talentPointsAvailable(talentTier(hero, talent)) > 0
						&& hero.pointsInTalent(talent) < talent.maxPoints()) {
					hero.upgradeTalent( talent );
				}
				break;
			case T_QUICKSLOT:
				int slot = intent.getInt( SLOT );
				Item qsItem = findItem( hero, intent.getInt( ITEM ) );
				if (slot >= 0 && slot < QuickSlot.SIZE){
					if (qsItem == null) hero.quickslot.clearSlot( slot );
					else hero.quickslot.setSlot( slot, qsItem );
					Item.updateQuickslot();
				}
				break;
		}
	}

	private static int talentTier( Hero hero, Talent talent ){
		for (int i = 0; i < hero.talents.size(); i++){
			if (hero.talents.get(i).containsKey(talent)) return i+1;
		}
		return 1;
	}
}
