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
import com.shatteredpixel.shatteredpixeldungeon.Badges;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.EnergyCrystal;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.Recipe;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.AlchemistsToolkit;
import com.shatteredpixel.shatteredpixeldungeon.items.bags.Bag;
import com.shatteredpixel.shatteredpixeldungeon.items.LiquidMetal;
import com.shatteredpixel.shatteredpixeldungeon.items.trinkets.TrinketCatalyst;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon;
import com.shatteredpixel.shatteredpixeldungeon.journal.Catalog;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.AlchemyScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.shatteredpixel.shatteredpixeldungeon.ui.Icons;
import com.shatteredpixel.shatteredpixeldungeon.ui.ItemButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.RedButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.windows.IconTitle;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndEnergizeItem;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndJournal;
import com.watabou.noosa.Game;
import com.watabou.noosa.audio.Sample;
import com.watabou.utils.Callback;

import java.util.ArrayList;

/**
 * Online coop: alchemy for the client's hero. The alchemy scene can't be shown on the other device,
 * so the host builds this window instead, which is mirrored like every other window. The logic is the
 * one of AlchemyScene and runs on the host with the remote hero's items, so random results (e.g. the
 * trinket catalyst) are rolled there.
 */
public class WndAlchemy extends Window {

	private static final int WIDTH_P = 120;
	private static final int WIDTH_L = 144;

	private static final int MARGIN     = 2;
	private static final int SLOT_SIZE  = 24;
	private static final int BTN_HEIGHT = 18;

	//the open alchemy window of each hero, for energizing and the trinket catalyst
	private static final ArrayList<WndAlchemy> open = new ArrayList<>();

	private final Hero hero;
	private final AlchemistsToolkit toolkit;
	private final int width;

	private final ItemButton[] inputs = new ItemButton[3];
	private final ItemButton[] outputs = new ItemButton[3];
	private final RedButton[] combines = new RedButton[3];
	private RenderedTextBlock energy;
	private RedButton btnCancel;
	private RedButton btnRepeat;
	private RedButton btnEnergize;
	private RedButton btnGuide;
	private float recipesTop;

	private ArrayList<Item> lastIngredients = new ArrayList<>();
	private Recipe lastRecipe = null;

	/**
	 * Opens the window for a hero controlled on the other device. Returns false for every other hero,
	 * who gets the alchemy scene as usual.
	 */
	public static boolean openRemote( Hero hero, AlchemistsToolkit toolkit ){
		if (!Party.isRemote(hero)) return false;
		Game.runOnRenderThread(new Callback() {
			@Override
			public void call() {
				GameScene.show(new WndAlchemy(hero, toolkit));
			}
		});
		return true;
	}

	public static WndAlchemy openFor( Hero hero ){
		for (WndAlchemy w : open){
			if (w.hero == hero) return w;
		}
		return null;
	}

	public WndAlchemy( Hero hero, AlchemistsToolkit toolkit ){
		super();
		this.hero = hero;
		this.toolkit = toolkit;
		width = PixelScene.landscape() ? WIDTH_L : WIDTH_P;
		open.add(this);

		IconTitle title = new IconTitle(Icons.get(Icons.ALCHEMY), Messages.get(AlchemyScene.class, "title"));
		title.setRect(0, 0, width, 0);
		add(title);
		float pos = title.bottom() + MARGIN;

		RenderedTextBlock text = PixelScene.renderTextBlock(Messages.get(AlchemyScene.class, "text"), 6);
		text.maxWidth(width);
		text.setPos(0, pos);
		add(text);
		pos = text.bottom() + 2*MARGIN;

		//the ingredients: an empty slot asks for an item, a filled one gives it back
		float gap = (width - 3*SLOT_SIZE) / 4f;
		for (int i = 0; i < inputs.length; i++){
			inputs[i] = new ItemButton(){
				@Override
				protected void onClick() {
					if (item() == null){
						GameScene.selectItem(itemSelector);
					} else {
						giveBack(item());
						item(null);
						updateState();
					}
				}
			};
			inputs[i].setRect(gap + i*(SLOT_SIZE + gap), pos, SLOT_SIZE, SLOT_SIZE);
			add(inputs[i]);
		}
		pos += SLOT_SIZE + 2*MARGIN;
		recipesTop = pos;

		//up to three recipes: craft button and what comes out
		for (int i = 0; i < combines.length; i++){
			final int slot = i;
			combines[i] = new RedButton(""){
				@Override
				protected void onClick() {
					combine(slot);
				}
			};
			combines[i].icon(new ItemSprite(ItemSpriteSheet.ENERGY));
			add(combines[i]);
			outputs[i] = new ItemButton();
			add(outputs[i]);
		}

		energy = PixelScene.renderTextBlock(9);
		energy.hardlight(0x44CCFF);
		add(energy);

		btnCancel = new RedButton(Messages.get(AlchemyScene.class, "cancel")){
			@Override
			protected void onClick() {
				clearSlots();
				updateState();
			}
		};
		btnCancel.multiline = true;
		add(btnCancel);

		btnRepeat = new RedButton(Messages.get(AlchemyScene.class, "repeat")){
			@Override
			protected void onClick() {
				if (lastRecipe != null) populate(lastIngredients);
			}
		};
		btnRepeat.multiline = true;
		add(btnRepeat);

		btnEnergize = new RedButton(Messages.get(AlchemyScene.class, "energize")){
			@Override
			protected void onClick() {
				WndEnergizeItem.openItemSelector();
			}
		};
		btnEnergize.icon(new ItemSprite(ItemSpriteSheet.ENERGY));
		btnEnergize.multiline = true;
		add(btnEnergize);

		btnGuide = new RedButton(Messages.get(AlchemyScene.class, "guide")){
			@Override
			protected void onClick() {
				GameScene.show(new Window(){
					{
						WndJournal.AlchemyTab t = new WndJournal.AlchemyTab();
						int w = PixelScene.landscape() ? WndJournal.WIDTH_L : WndJournal.WIDTH_P;
						int h = PixelScene.landscape() ? WndJournal.HEIGHT_L + 8 : WndJournal.HEIGHT_P + 10;
						resize(w, h);
						add(t);
						t.setRect(0, 0, w, h);
					}
				});
			}
		};
		btnGuide.icon(new ItemSprite(ItemSpriteSheet.ALCH_PAGE));
		add(btnGuide);

		updateState();

		TrinketCatalyst cata = hero.belongings.getItem(TrinketCatalyst.class);
		if (cata != null && cata.hasRolledTrinkets()){
			GameScene.show(new TrinketCatalyst.WndTrinket(cata));
		}
	}

	private final WndBag.ItemSelector itemSelector = new WndBag.ItemSelector() {
		@Override
		public String textPrompt() {
			return Messages.get(AlchemyScene.class, "select");
		}

		@Override
		public boolean itemSelectable( Item item ) {
			return Recipe.usableInRecipe(item);
		}

		@Override
		public void onSelect( Item item ) {
			if (item == null || isDestroyed() || !hero.belongings.backpack.contains(item)) return;
			for (ItemButton input : inputs){
				if (input.item() == null){
					Bag bag = hero.belongings.backpack;
					input.item(item instanceof LiquidMetal || item instanceof MissileWeapon
							? item.detachAll(bag) : item.detach(bag));
					break;
				}
			}
			updateState();
		}
	};

	private ArrayList<Item> ingredients(){
		ArrayList<Item> result = new ArrayList<>();
		for (ItemButton input : inputs){
			if (input.item() != null) result.add(input.item());
		}
		return result;
	}

	private int availableEnergy(){
		return Dungeon.energy + (toolkit != null ? toolkit.availableEnergy() : 0);
	}

	//shows the recipes for the current ingredients and lays out the rest of the window below them
	public void updateState(){
		ArrayList<Item> ingredients = ingredients();
		ArrayList<Recipe> recipes = Recipe.findRecipes(ingredients);

		float pos = recipesTop;
		for (int i = 0; i < combines.length; i++){
			boolean shown = i < recipes.size();
			combines[i].visible = combines[i].active = shown;
			outputs[i].visible = outputs[i].active = shown;
			if (!shown){
				outputs[i].item(null);
				continue;
			}
			Recipe recipe = recipes.get(i);
			int cost = recipe.cost(ingredients);
			outputs[i].item(recipe.sampleOutput(ingredients));
			outputs[i].setRect(width - SLOT_SIZE, pos, SLOT_SIZE, SLOT_SIZE);
			combines[i].text(Messages.get(AlchemyScene.class, "craft") + " (" + cost + ")");
			combines[i].setRect(0, pos + (SLOT_SIZE - BTN_HEIGHT)/2f, width - SLOT_SIZE - MARGIN, BTN_HEIGHT);
			combines[i].enable(cost <= availableEnergy());
			pos += SLOT_SIZE + MARGIN;
		}
		if (!recipes.isEmpty()) pos += MARGIN;

		String energyText = Messages.get(AlchemyScene.class, "energy") + " " + Dungeon.energy;
		if (toolkit != null) energyText += "+" + toolkit.availableEnergy();
		energy.text(energyText);
		energy.setPos((width - energy.width()) / 2f, pos);
		pos = energy.bottom() + 2*MARGIN;

		float half = (width - MARGIN) / 2f;
		btnCancel.setRect(0, pos, half, BTN_HEIGHT);
		btnCancel.enable(!ingredients.isEmpty());
		btnRepeat.setRect(half + MARGIN, pos, half, BTN_HEIGHT);
		btnRepeat.enable(lastRecipe != null && ingredients.isEmpty());
		pos += BTN_HEIGHT + MARGIN;
		btnEnergize.setRect(0, pos, half, BTN_HEIGHT);
		btnGuide.setRect(half + MARGIN, pos, half, BTN_HEIGHT);
		pos += BTN_HEIGHT;

		resize(width, (int) pos);
	}

	private void combine( int slot ){
		ArrayList<Item> ingredients = ingredients();
		if (ingredients.isEmpty()) return;

		ArrayList<Recipe> recipes = Recipe.findRecipes(ingredients);
		if (recipes.size() <= slot) return;
		Recipe recipe = recipes.get(slot);
		int cost = recipe.cost(ingredients);
		if (cost > availableEnergy()) return;

		lastIngredients.clear();
		for (Item i : ingredients){
			lastIngredients.add(i.duplicate());
		}

		if (toolkit != null){
			cost = toolkit.consumeEnergy(cost);
		}
		Catalog.countUses(EnergyCrystal.class, cost);
		Dungeon.energy -= cost;

		Item result = recipe.brew(ingredients);
		lastRecipe = recipe;
		if (result != null){
			craftItem(result);
		} else {
			removeUsedUp();
			updateState();
		}
	}

	//also called when the trinket catalyst's reward is chosen
	public void craftItem( Item result ){
		Sample.INSTANCE.play(Assets.Sounds.PUFF);
		if (!result.collect(hero.belongings.backpack)){
			Dungeon.level.drop(result, hero.pos);
		}
		Statistics.itemsCrafted++;
		Badges.validateItemsCrafted();
		removeUsedUp();
		updateState();
	}

	private void removeUsedUp(){
		for (ItemButton input : inputs){
			Item item = input.item();
			if (item == null) continue;
			if (item.quantity() <= 0) input.item(null);
			else input.slot().updateText();
		}
	}

	//energy changed from outside (energizing an item)
	public void onEnergy(){
		Sample.INSTANCE.play(Assets.Sounds.LIGHTNING);
		updateState();
	}

	private void populate( ArrayList<Item> toFind ){
		clearSlots();
		int curslot = 0;
		for (Item finding : toFind){
			int needed = finding.quantity();
			ArrayList<Item> found = hero.belongings.getAllSimilar(finding);
			while (!found.isEmpty() && needed > 0 && curslot < inputs.length){
				Item detached;
				if (finding instanceof LiquidMetal || finding instanceof MissileWeapon) {
					detached = found.get(0).detachAll(hero.belongings.backpack);
				} else {
					detached = found.get(0).detach(hero.belongings.backpack);
				}
				inputs[curslot].item(detached);
				curslot++;
				needed -= detached.quantity();
				if (detached == found.get(0)) {
					found.remove(0);
				}
			}
		}
		updateState();
	}

	private void giveBack( Item item ){
		if (!item.collect(hero.belongings.backpack)){
			Dungeon.level.drop(item, hero.pos);
		}
	}

	private void clearSlots(){
		for (ItemButton input : inputs){
			if (input.item() != null){
				giveBack(input.item());
				input.item(null);
			}
		}
	}

	@Override
	public void destroy() {
		//the ingredients go back to the backpack however the window closes
		clearSlots();
		open.remove(this);
		super.destroy();
	}
}
