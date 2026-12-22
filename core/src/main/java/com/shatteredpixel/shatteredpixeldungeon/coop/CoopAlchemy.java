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

import com.shatteredpixel.shatteredpixeldungeon.Badges;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.spells.SpiritForm;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetSession;
import com.shatteredpixel.shatteredpixeldungeon.items.EnergyCrystal;
import com.shatteredpixel.shatteredpixeldungeon.items.EquipableItem;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.LiquidMetal;
import com.shatteredpixel.shatteredpixeldungeon.items.Recipe;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.AlchemistsToolkit;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon;
import com.shatteredpixel.shatteredpixeldungeon.journal.Catalog;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndEnergizeItem;
import com.watabou.utils.Bundle;

import java.util.ArrayList;

/**
 * Online coop: alchemy for the client's hero. The client shows the same alchemy scene as the host,
 * only brewing and energizing are done by the host with the remote hero's items, so random results
 * (e.g. the trinket catalyst) are rolled there.
 */
public class CoopAlchemy {

	public static final int NO_TOOLKIT = -1;
	//the toolkit of the cleric's spirit form, which isn't in the backpack
	public static final int SPIRIT_TOOLKIT = -2;

	public static AlchemistsToolkit findToolkit( Hero hero, int id ){
		Object found = CoopInput.findItem(hero, id);
		SpiritForm.SpiritFormBuff form = hero.buff(SpiritForm.SpiritFormBuff.class);
		if (id == SPIRIT_TOOLKIT && form != null) found = form.artifact();
		return found instanceof AlchemistsToolkit ? (AlchemistsToolkit) found : null;
	}

	/**
	 * Opens the alchemy scene on the device of a hero controlled there. Returns false for every other
	 * hero, who gets the scene on this device as usual.
	 */
	public static boolean openRemote( Hero hero, AlchemistsToolkit toolkit ){
		if (!Party.isRemote(hero)) return false;
		Bundle b = NetSession.message("alchemy");
		b.put("toolkit", toolkit == null ? NO_TOOLKIT
				: hero.belongings.contains(toolkit) ? toolkit.itemId() : SPIRIT_TOOLKIT);
		NetSession.send(b);
		return true;
	}

	//ids: the backpack items in the input slots, slot: which of the recipes
	public static void brew( Hero hero, int[] ids, int slot, int toolkitId ){
		ArrayList<Item> ingredients = new ArrayList<>();
		for (int id : ids){
			Item item = CoopInput.findItem(hero, id);
			if (item == null || item.quantity() <= 0 || !Recipe.usableInRecipe(item)) break;
			ingredients.add(item instanceof LiquidMetal || item instanceof MissileWeapon
					? item.detachAll(hero.belongings.backpack) : item.detach(hero.belongings.backpack));
		}
		AlchemistsToolkit toolkit = findToolkit(hero, toolkitId);

		ArrayList<Recipe> recipes = Recipe.findRecipes(ingredients);
		Recipe recipe = ingredients.size() == ids.length && slot >= 0 && slot < recipes.size() ? recipes.get(slot) : null;
		int cost = recipe != null ? recipe.cost(ingredients) : 0;
		if (recipe != null && cost <= Dungeon.energy + (toolkit != null ? toolkit.availableEnergy() : 0)){
			if (toolkit != null) cost = toolkit.consumeEnergy(cost);
			Catalog.countUses(EnergyCrystal.class, cost);
			Dungeon.energy -= cost;
			Item result = recipe.brew(ingredients);

			Bundle b = NetSession.message("alchres");
			if (result != null){
				b.put("item", result);
				if (!result.collect(hero.belongings.backpack)) Dungeon.level.drop(result, hero.pos);
				Statistics.itemsCrafted++;
				Badges.validateItemsCrafted();
			}
			NetSession.send(b);
		}
		//what wasn't used up goes back to the backpack
		for (Item item : ingredients){
			if (item.quantity() > 0 && !item.collect(hero.belongings.backpack)){
				Dungeon.level.drop(item, hero.pos);
			}
		}
	}

	public static void energize( Hero hero, int id, int quantity ){
		Item item = CoopInput.findItem(hero, id);
		if (item == null || quantity <= 0 || !WndEnergizeItem.selector.itemSelectable(item)) return;
		if (quantity >= item.quantity()){
			if (item.isEquipped(hero) && !((EquipableItem) item).doUnequip(hero, false)) return;
			item.detachAll(hero.belongings.backpack);
		} else {
			Item part = item.split(quantity);
			if (part == null) return;
			item = part;
		}
		Dungeon.energy += item.energyVal();
		item.identify();
		Bundle b = NetSession.message("alchres");
		b.put("energy", true);
		NetSession.send(b);
	}
}
