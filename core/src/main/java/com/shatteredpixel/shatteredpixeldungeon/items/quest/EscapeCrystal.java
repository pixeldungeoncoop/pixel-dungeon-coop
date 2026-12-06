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

package com.shatteredpixel.shatteredpixeldungeon.items.quest;

import com.shatteredpixel.shatteredpixeldungeon.coop.CoopUI;
import com.shatteredpixel.shatteredpixeldungeon.coop.Party;
import com.shatteredpixel.shatteredpixeldungeon.coop.CoopRules;
import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Imp;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.VaultTokenDoor;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.quest.vault.VaultBossElemental;
import com.shatteredpixel.shatteredpixeldungeon.items.BrokenSeal;
import com.shatteredpixel.shatteredpixeldungeon.items.EquipableItem;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.Wand;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MagesStaff;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.VaultLevel;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.quest.vault.VaultFinalRoom;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.InterlevelScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ImpSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndError;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndOptions;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndTitledMessage;
import com.watabou.noosa.Game;
import com.watabou.noosa.audio.Sample;
import com.watabou.utils.Bundle;
import com.watabou.utils.Reflection;

import java.util.ArrayList;

public class EscapeCrystal extends Item {

	{
		image = ItemSpriteSheet.ESCAPE;

		unique = true;

		defaultAction = AC_USE;
	}

	public static final String AC_USE = "USE";

	@Override
	public ArrayList<String> actions(Hero hero) {
		ArrayList<String> actions = new ArrayList<>(); //no drop or throw
		actions.add(AC_USE);
		return actions;
	}

	@Override
	public void execute( final Hero hero, String action ) {

		super.execute(hero, action);

		if (action.equals( AC_USE )) {

			if (Dungeon.level instanceof VaultLevel && !CoopRules.canChangeFloorVoluntarily(hero)){
				return;
			}

			if (Dungeon.level instanceof VaultLevel){

				//pre-v4.0.0 saves still in the vault tester area
				if (Imp.Quest.isOld()){
					leaveVault(null, hero, 0);
					return;
				}

				int score = 0;

				//firstly, score is always a full 4k if a hero has the statue
				if (Party.anyHero(h -> h.belongings.getItem(ImpStatue.class) != null)){
					score = 4000;
				} else {
					//otherwise there is partial score, to a max of 3k:

					//1,000 for exploring up to 80% of the level
					score += (int) (1000 * Dungeon.level.levelExplorePercent(Dungeon.depth));

					//1,000 for collecting tokens (100 each), plus a 250 bonus for opening the door
					boolean doorOpened = true;
					for (Char ch : Dungeon.level.mobs){
						if (ch instanceof VaultTokenDoor){
							doorOpened = false;
							break;
						}
					}
					if (doorOpened){
						score += 1250; //1000 for tokens, 250 for door
					} else {
						//coop: the tokens of all heroes count
						int tokenCount = 0;
						for (Hero h : Party.heroes) {
							Item tokens = h.belongings.getItem(DwarfToken.class);
							if (tokens != null) tokenCount += tokens.quantity();
						}
						score += Math.min(1000, 100*tokenCount);
					}

					//up to 750 for damaging/killing the boss elemental
					VaultFinalRoom r = (VaultFinalRoom) ((VaultLevel) Dungeon.level).room(VaultFinalRoom.class);
					if (r.elementalWasSummoned()){
						boolean elementalFound = false;
						for (Char ch : Dungeon.level.mobs){
							if (ch instanceof VaultBossElemental){
								elementalFound = true;
								score += (int) (750 * (ch.HP/(float)ch.HT));
								break;
							}
						}
						if (!elementalFound){
							//some poor sucker is absolutely going to kill the boss, not take the statue,
							// and then be forced to leave by a golem or something
							score += 750;
						}
					}

					//finally, score is rounded down to the nearest 50 points
					score = (score/50)*50;

				}

				//at least 50 score needed to leave (leaving entrance, basically)
				if (score < 50){
					GameScene.show(new WndTitledMessage(new ImpSprite(),
							Messages.titleCase(Messages.get(Imp.class, "name")),
							Messages.get(EscapeCrystal.class, "leaving_start")));
				} else {
					String message;
					//50-249: no loot
					if (score < 250)        message = Messages.get(EscapeCrystal.class, "leaving_early");
					//250-499: can take a consumable
					else if (score < 500)   message = Messages.get(EscapeCrystal.class, "leaving_minimal_explored");
					//500-999: can take consumable or equipment, no higher than +0
					else if (score < 1000)  message = Messages.get(EscapeCrystal.class, "leaving_partly_explored");
					//1000-1999: gets shop, can take consumable or equipment, no higher than +1
					else if (score < 2000)  message = Messages.get(EscapeCrystal.class, "leaving_mostly_explored");
					//2000-3999: gets shop, can take consumable or equipment, no higher than +2
					else if (score < 4000)  message = Messages.get(EscapeCrystal.class, "leaving_partial_victory");
					//4000: gets shop, can take any item they like
					else                    message = Messages.get(EscapeCrystal.class, "leaving_victory");

					int finalScore = score;
					GameScene.show(new WndOptions(new ImpSprite(),
							Messages.titleCase(Messages.get(Imp.class, "name")),
							message,
							Messages.get(EscapeCrystal.class, "leaving_yes"),
							Messages.get(EscapeCrystal.class, "leaving_no")) {
						@Override
						protected void onSelect(int index) {
							if (index == 0) {
								if (finalScore >= 250) {
									WndBag.ItemSelector rewardSelector = new WndBag.ItemSelector(){

										@Override
										public String textPrompt() {
											return Messages.get(EscapeCrystal.class, "prompt");
										}

										@Override
										public boolean itemSelectable(Item item) {
											if (item instanceof EscapeCrystal){
												return false;
											}
											//lowest reward, just a consumable
											if (finalScore < 500){
												return !item.unique && !(item instanceof EquipableItem || item instanceof Wand);
											//mid rewards, consumable or equipment at a max of +0/+1/+2
											} else if (finalScore < 4000){
												int maxLevel = 0;
												if (finalScore >= 1000) maxLevel++;
												if (finalScore >= 2000) maxLevel++;
												if (item instanceof MagesStaff){
													return ((MagesStaff) item).wandClass() != null
															&& item.level() <= maxLevel+1; //+1 to account for staff's level
												} else if (item instanceof Armor && ((Armor) item).checkSeal() != null){
													return item.level() <= maxLevel+1; //+1 to account for seal's level
												} else {
													return item.level() <= maxLevel && !item.unique;
												}
											//full reward, any item that isn't unique
											} else {
												if (item instanceof MagesStaff){
													return ((MagesStaff) item).wandClass() != null;
												}
												return !item.unique;
											}
										}

										@Override
										public void onSelect(Item item) {
											if (item != null){

												String desc = Messages.get(EscapeCrystal.class, "leaving_item");

												if (item instanceof Armor && ((Armor) item).checkSeal() != null){
													desc += "\n\n" + Messages.get(EscapeCrystal.class, "leaving_seal");
												} else if (item instanceof MagesStaff){
													desc += "\n\n" + Messages.get(EscapeCrystal.class, "leaving_staff");
												//can only take 1 of a consumable item
												} if (item.quantity() > 0 && !(item instanceof EquipableItem)){
													item = item.duplicate().quantity(1);
												}

												Item finalItem = item;
												//the hero who carried the item keeps it (E47)
												Hero rewardOwner = Party.ownerOf(item) != null ? Party.ownerOf(item) : hero;
												GameScene.show(new WndOptions(
														new ItemSprite(finalItem),
														Messages.titleCase(finalItem.title()),
														desc,
														Messages.get(EscapeCrystal.class, "leaving_yes"),
														Messages.get(EscapeCrystal.class, "leaving_no")){
													@Override
													protected void onSelect(int index) {
														if (index == 0){
															leaveVault(finalItem, rewardOwner, finalScore);
														}
														super.onSelect(index);
													}
												});

											}
										}
									};
									//coop: the reward can be chosen from the vault finds of every hero (E47)
									if (Party.isCoop()){
										String[] names = new String[Party.size()];
										for (int i = 0; i < Party.size(); i++) names[i] = CoopUI.name(Party.get(i));
										GameScene.show(new WndOptions(new ImpSprite(),
												Messages.titleCase(Messages.get(Imp.class, "name")),
												Messages.get(EscapeCrystal.class, "coop_choose_hero"),
												names){
											@Override
											protected void onSelect(int index) {
												GameScene.show(new WndBag(Party.get(index).belongings.backpack, rewardSelector));
											}
										});
									} else {
										GameScene.selectItem(rewardSelector);
									}
								} else {
									leaveVault(null, hero, finalScore);
								}
							}
						}
					});
				}

			} else {
				if (storedItems == null || !storedItems.contains(BELONGINGS)){
					GameScene.show(new WndError(Messages.get(EscapeCrystal.class, "error_start") + "\n\n" +
							Messages.get(EscapeCrystal.class, "error_no_items")));
					detachAll(hero.belongings.backpack);
				} else {
					GameScene.show(new WndError(Messages.get(EscapeCrystal.class, "error_start") + "\n\n" +
							Messages.get(EscapeCrystal.class, "error_with_items")));
				}

			}

		}

	}

	private void leaveVault( Item preserve, Hero preserveOwner, int score ){
		Sample.INSTANCE.play(Assets.Sounds.TELEPORT);

		Hero user = Party.acting();
		for (Hero h : Party.heroes) {
			h.live(); //clears all non-persist buffs, resets hunger/regen
			h.HP = h.HT; //full heal
		}

		//logic for removing Warrior's Seal or Mage's staff
		if (preserve instanceof Armor && ((Armor) preserve).checkSeal() != null){
			BrokenSeal seal = ((Armor) preserve).checkSeal();
			Armor.Glyph attached = seal.getGlyph();
			((Armor) preserve).detachSeal();
			//glyph always gets preserved
			if (((Armor) preserve).glyph == null && attached != null){
				((Armor) preserve).inscribe(attached);
			}
		} else if (preserve instanceof MagesStaff){
			Wand w = Reflection.newInstance(((MagesStaff) preserve).wandClass());
			w.identify(false);
			w.upgrade(preserve.level()-1);
			preserve = w;
		}

		Hero crystalHolder = holder();
		restorePartyBelongings(preserve, preserveOwner);
		for (Hero h : Party.heroes) {
			h.updateHT(false);
		}
		detachAll(crystalHolder.belongings.backpack);
		if (!Imp.Quest.isOld()) Imp.Quest.complete(score);

		Level.beforeTransition();
		//the partner is taken along (E45)
		Party.transitionLeader = user;
		InterlevelScene.curTransition = new LevelTransition(Dungeon.level,
				user.pos,
				LevelTransition.Type.BRANCH_ENTRANCE,
				Dungeon.depth,
				0,
				LevelTransition.Type.BRANCH_EXIT);
		InterlevelScene.mode = InterlevelScene.Mode.ASCEND;
		Game.switchScene(InterlevelScene.class);
	}

	public static String BELONGINGS = "belongings";
	public static String QUICKSLOTS = "quickslots";
	public static String GOLD       = "gold";
	public static String ENERGY     = "energy";

	//coop: the inventories of all heroes are stored individually, gold and energy once (E47)
	private static String heroKey( String key, int heroIndex ){
		return heroIndex == 0 ? key : key + "_" + heroIndex;
	}

	public void storeHeroBelongings( Hero hero ){
		storePartyBelongings();
	}

	public void storePartyBelongings(){
		storedItems = new Bundle();

		for (int i = 0; i < Party.size(); i++) {
			Hero hero = Party.get(i);

			Bundle belongings = new Bundle();
			hero.belongings.storeInBundle(belongings);
			storedItems.put(heroKey(BELONGINGS, i), belongings);

			Bundle quickslots = new Bundle();
			hero.quickslot.storePlaceholders(quickslots);
			storedItems.put(heroKey(QUICKSLOTS, i), quickslots);

			hero.quickslot.reset();
			hero.belongings.clear();
		}

		storedItems.put(GOLD, Dungeon.gold);
		storedItems.put(ENERGY, Dungeon.energy);

		updateQuickslot();
		Dungeon.gold = Dungeon.energy = 0;
	}

	public void restoreHeroBelongings( Hero hero, Item preserve ){
		restorePartyBelongings(preserve, hero);
	}

	/**
	 * Gives every hero their stored inventory back.
	 * @param preserve the vault item one hero may keep (E15, E47)
	 * @param preserveOwner the hero who carried that item, they keep it
	 */
	public void restorePartyBelongings( Item preserve, Hero preserveOwner ){
		//we detach the item being preserved first, to cancel any equip-based buffs (e.g. wand charging)
		if (preserve != null && preserveOwner != null) {
			preserve.detachAll(preserveOwner.belongings.backpack);
		}

		for (int i = 0; i < Party.size(); i++) {
			Hero hero = Party.get(i);
			if (!storedItems.contains(heroKey(BELONGINGS, i))) continue;

			hero.belongings.clear();

			hero.quickslot.reset();
			hero.quickslot.restorePlaceholders(storedItems.getBundle(heroKey(QUICKSLOTS, i)));

			hero.belongings.restoreFromBundle(storedItems.getBundle(heroKey(BELONGINGS, i)));
		}
		updateQuickslot();

		Dungeon.gold = storedItems.getInt(GOLD);
		Dungeon.energy = storedItems.getInt(ENERGY);

		if (preserve != null){
			Hero receiver = preserveOwner != null ? preserveOwner : Party.first();
			if (!preserve.collect(receiver.belongings.backpack)) {
				//if hero's inventory is full, the Imp drops the reward
				Imp.Quest.reward = preserve;
			}
		}

		storedItems = null;
	}

	@Override
	public boolean isUpgradable() {
		return false;
	}

	@Override
	public boolean isIdentified() {
		return true;
	}

	public Bundle storedItems;

	public static String STORED_ITEMS = "stored_items";

	@Override
	public void storeInBundle(Bundle bundle) {
		super.storeInBundle(bundle);
		bundle.put(STORED_ITEMS, storedItems);
	}

	@Override
	public void restoreFromBundle(Bundle bundle) {
		super.restoreFromBundle(bundle);
		storedItems = bundle.getBundle(STORED_ITEMS);
	}
}
