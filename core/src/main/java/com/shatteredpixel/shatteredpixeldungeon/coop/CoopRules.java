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

import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.quest.Pickaxe;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Blacksmith;
import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Hunger;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Regeneration;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroAction;
import com.shatteredpixel.shatteredpixeldungeon.coop.bot.BotPartner;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.Net;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetClient;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetHost;
import com.shatteredpixel.shatteredpixeldungeon.effects.SpellSprite;
import com.shatteredpixel.shatteredpixeldungeon.items.Ankh;
import com.shatteredpixel.shatteredpixeldungeon.items.LostBackpack;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTeleportation;
import com.shatteredpixel.shatteredpixeldungeon.journal.Catalog;
import com.shatteredpixel.shatteredpixeldungeon.journal.Notes;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.watabou.noosa.audio.Sample;
import com.watabou.utils.Bundle;

import java.util.HashMap;
import java.util.Map;

/**
 * Coop game rules which concern the whole party: floor changes, the ankh, etc.
 */
public class CoopRules {

	/**
	 * Voluntary floor changes (stairs, jumping into chasms, beacons, scroll of passage, escape crystal...)
	 * are blocked while a hero is downed (E28). Shows a message and returns false if blocked.
	 */
	public static boolean canChangeFloorVoluntarily( Hero hero ){
		if (!Party.isCoop()) return true;
		if (Party.anyDowned()){
			GLog.w( Messages.get(CoopRules.class, "revive_first") );
			return false;
		}
		return true;
	}

	/**
	 * Stairs can only be used if every hero is close to the stairs (E27) and nobody is downed (E28).
	 */
	public static boolean canUseStairs( Hero hero ){
		if (!canChangeFloorVoluntarily( hero )) return false;
		for (Hero h : Party.heroes){
			if (h != hero && Dungeon.level.distance( h.pos, hero.pos ) > BalanceParam.STAIRS_DISTANCE.get()){
				GLog.w( Messages.get(CoopRules.class, "wait_partner", CoopUI.logName(h)) );
				return false;
			}
		}
		return true;
	}

	/**
	 * Every hero digs with a pickaxe of their own while the blacksmith's quest runs (E82). Games which were
	 * already in it when this came get the second pickaxe on the next floor change or load. Host only.
	 */
	public static void handOutPickaxes(){
		if (!Party.isCoop() || Net.isClient() || !Blacksmith.Quest.given() || Blacksmith.Quest.completed()) return;
		boolean questRuns = false;
		for (Hero h : Party.heroes){
			if (h.belongings.getItem( Pickaxe.class ) != null) questRuns = true;
		}
		if (!questRuns) return;
		for (Hero h : Party.heroes){
			if (h.belongings.getItem( Pickaxe.class ) != null) continue;
			Item pick = new Pickaxe().identify( false );
			if (!pick.collect( h.belongings.backpack )){
				Dungeon.level.drop( pick, h.pos );
			}
			GLog.i( Messages.get( CoopUI.class, "second_pickaxe", CoopUI.logName( h ) ) );
		}
	}

	/**
	 * Called during every level switch that is not a game load:
	 * downed heroes who are carried along by an involuntary floor change get up again (E28, E36).
	 */
	public static void onFloorChanged(){
		for (Hero h : Party.heroes){
			if (h.isDowned()){
				h.reviveFromDowned( BalanceParam.INVOLUNTARY_REVIVE_HP.factor(), null );
			}
		}
	}

	/**
	 * Coop version of an unblessed ankh: the hero loses their backpack like in solo play,
	 * but the level is never regenerated. The hero gets up on a free cell of the current level (E26).
	 * Like the default choice in solo, the equipped weapon and armor are kept.
	 */
	public static void ankhResurrect( Hero hero, Ankh ankh ){
		Statistics.ankhsUsed++;
		Catalog.countUse(Ankh.class);
		ankh.detach(hero.belongings.backpack);

		if (hero.belongings.weapon() != null) hero.belongings.weapon().keptThoughLostInvent = true;
		if (hero.belongings.armor() != null) hero.belongings.armor().keptThoughLostInvent = true;

		int invPos = hero.pos;
		hero.resurrect();

		int newPos = -1;
		if (Dungeon.level.locked){
			//sealed arenas: stay inside, next to the partner if possible
			Hero partner = Party.partnerOf(hero);
			newPos = CoopLevels.cellNear(Dungeon.level, partner != null ? partner.pos : invPos, hero);
		} else {
			int tries = 0;
			do {
				newPos = Dungeon.level.randomRespawnCell(hero);
				tries++;
			//prevents spawning on traps or plants, prefers farther locations first
			} while (newPos != -1 && tries < 1000 && (Dungeon.level.traps.get(newPos) != null
					|| (Dungeon.level.plants.get(newPos) != null && tries < 500)
					|| Dungeon.level.trueDistance(invPos, newPos) <= 30 - (tries/10)));
			if (newPos == -1) newPos = CoopLevels.cellNear(Dungeon.level, invPos, hero);
		}

		if (Dungeon.level.map[newPos] == Terrain.HIGH_GRASS || Dungeon.level.map[newPos] == Terrain.FURROWED_GRASS){
			Dungeon.level.map[newPos] = Terrain.GRASS;
			GameScene.updateMap(newPos);
		}

		LostBackpack pack = new LostBackpack();
		pack.ownerId = hero.id();
		Dungeon.level.drop(pack, invPos).sprite.drop();
		Notes.add(Notes.Landmark.LOST_PACK);

		if (hero.sprite != null) {
			hero.sprite.revive();
			ScrollOfTeleportation.appear(hero, newPos);
			SpellSprite.show(hero, SpellSprite.ANKH);
		} else {
			hero.pos = newPos;
		}
		Sample.INSTANCE.play(Assets.Sounds.TELEPORT);
		GLog.w( Messages.get(CoopRules.class, "ankh_revive", CoopUI.logName(hero)) );
		Dungeon.observe();
		GameScene.updateFog();
	}

	/**
	 * One input only lasts until the partner's next turn, e.g. a long walk stops there and the player
	 * decides again (or resumes it). CoopOverlay shows how far that is.
	 * Called on the actor thread when a hero starts waiting for input.
	 */
	public static void onTurnStart( Hero hero ){
		resumeStoppedBuffs( hero );
		//an action without effect gives the hero its turn back without spending time (E69): that is
		//the same turn, the partner's input goes on
		boolean sameTurn = hero.turnStartTime == Actor.now();
		hero.turnStartTime = Actor.now();
		hero.partnerTurnsSinceInput = 0;
		hero.actedSinceInput = false;
		//only a partner who can act ends the other hero's input
		if (sameTurn || !Party.isStanding( hero )) return;
		for (Hero h : Party.heroes){
			//with equal time both players give their input before either acts, that doesn't count
			if (h != hero && h.actedSinceInput) h.partnerTurnsSinceInput++;
			//cut off right now, not only when that hero acts again: its player sees the pause sign and
			//the resume button while the partner chooses, instead of a hero who just stands there
			if (h != hero && inputExpired( h )) h.expireInput();
		}
	}

	//regeneration and hunger used to stop for good while their hero was downed, saves from back then
	//still have them stopped (time Float.MAX_VALUE): they go on from now
	private static void resumeStoppedBuffs( Hero hero ){
		if (!hero.isAlive()) return;
		for (Buff b : hero.buffs()){
			if ((b instanceof Regeneration || b instanceof Hunger) && b.cooldown() > 1_000_000f){
				b.timeToNow();
			}
		}
	}

	//true if the hero's current action has to stop because the partner had a turn since the input
	public static boolean inputExpired( Hero hero ){
		if (!Party.isCoop() || hero.curAction == null || hero.partnerTurnsSinceInput <= 0) return false;
		HeroAction a = hero.curAction;
		//already there: what is left (picking up, opening, taking the stairs, unlocking, talking) is part
		//of the same input and not cut off by the partner's turn
		//(a walk which just reached its goal isn't cut off either, there is nothing left of it)
		boolean arrived = a.dst == hero.pos
				|| Dungeon.level != null && Dungeon.level.adjacent(hero.pos, a.dst)
					&& (a instanceof HeroAction.Unlock || a instanceof HeroAction.Interact);
		if (arrived) return false;
		//fast forward: the way to the goal goes on after the partner's turn, unless something interrupts
		//it as usual. Not for attacks, the enemy has moved meanwhile.
		return !(fastForward(hero) && !(a instanceof HeroAction.Attack));
	}

	//online: goals chosen while the hero couldn't act (CoopInput.planAhead), by hero, until the actor
	//thread can take them between two acts
	private static final HashMap<Hero, Integer> pendingPlans = new HashMap<>();

	public static void planAhead( Hero hero, int cell ){
		if (hero.ready && Actor.currentActor() == hero && Actor.threadWaiting()){
			//its turn came meanwhile: a normal input
			Bundle b = new Bundle();
			b.put( CoopInput.TYPE, CoopInput.T_CELL );
			b.put( CoopInput.CELL, cell );
			CoopInput.apply( hero, b );
		} else if (Actor.threadWaiting()){
			applyPlan( hero, cell );
		} else {
			synchronized (pendingPlans){
				pendingPlans.put( hero, cell );
			}
		}
	}

	//the goal which is waiting to be taken over, or null
	public static Integer pendingPlan( Hero hero ){
		synchronized (pendingPlans){
			return pendingPlans.get( hero );
		}
	}

	//actor thread, between two acts (NetHost.betweenActs)
	public static void applyPendingPlans(){
		synchronized (pendingPlans){
			if (pendingPlans.isEmpty()) return;
			for (Map.Entry<Hero, Integer> e : pendingPlans.entrySet()){
				applyPlan( e.getKey(), e.getValue() );
			}
			pendingPlans.clear();
		}
	}

	private static void applyPlan( Hero hero, int cell ){
		if (hero.ready || !hero.isAlive() || hero.isDowned() || !Party.heroes.contains( hero )) return;
		hero.lastAction = null;
		if (cell == hero.pos){
			hero.curAction = null;
			hero.resting = false;
		} else if (!hero.handle( cell )){
			return;
		}
		//a new input: it lasts until the partner's next turn again
		hero.partnerTurnsSinceInput = 0;
		hero.actedSinceInput = false;
		Net.debug("hero " + Party.indexOf(hero) + " plans " + cell + ": "
				+ (hero.curAction == null ? "stop" : hero.curAction.getClass().getSimpleName()));
	}

	private static final int FIGHT_TURNS = 3;

	//the player's choice whether long walks go on by themselves after the partner's turn
	public static boolean fastForward( Hero hero ){
		//the bot moves with every step of the player and must not cut off their walks. It decides again itself
		//every turn as soon as it may be needed. While it fights, the player's walk only lasts a few turns
		if (Net.isHost() && NetHost.bot) return Party.isRemote(hero) ? !BotPartner.alert()
				: hero.partnerTurnsSinceInput < FIGHT_TURNS || !BotPartner.fights();
		if (Net.isHost() && Party.isRemote(hero)) return NetHost.clientFastForward;
		return SPDSettings.coopFastForward();
	}

	//changed on this device: online the host has to know the client's choice
	public static void setFastForward( boolean value ){
		SPDSettings.coopFastForward(value);
		if (Net.isClient()) NetClient.sendFastForward();
	}
}
