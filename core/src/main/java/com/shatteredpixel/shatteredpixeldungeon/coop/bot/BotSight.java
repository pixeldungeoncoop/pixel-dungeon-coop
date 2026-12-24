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
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Burning;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Ooze;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.ChampionEnemy;
import com.shatteredpixel.shatteredpixeldungeon.ui.BuffIndicator;
import com.shatteredpixel.shatteredpixeldungeon.ui.ActionIndicator;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Piranha;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.blobs.*;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Hunger;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Goo;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Pylon;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.RotHeart;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.RotLasher;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Statue;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Tengu;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.NPC;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.npcs.Shopkeeper;
import com.shatteredpixel.shatteredpixeldungeon.coop.BalanceParam;
import com.shatteredpixel.shatteredpixeldungeon.coop.Party;
import com.shatteredpixel.shatteredpixeldungeon.coop.ReviveCooldown;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.Key;
import com.shatteredpixel.shatteredpixeldungeon.items.EnergyCrystal;
import com.shatteredpixel.shatteredpixeldungeon.items.Gold;
import com.shatteredpixel.shatteredpixeldungeon.items.journal.DocumentPage;
import com.shatteredpixel.shatteredpixeldungeon.items.journal.Guidebook;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MagesStaff;
import com.shatteredpixel.shatteredpixeldungeon.items.rings.Ring;
import com.shatteredpixel.shatteredpixeldungeon.items.artifacts.Artifact;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.Waterskin;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.shatteredpixel.shatteredpixeldungeon.items.food.Blandfruit;
import com.shatteredpixel.shatteredpixeldungeon.items.food.Food;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.CrystalKey;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.GoldenKey;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.IronKey;
import com.shatteredpixel.shatteredpixeldungeon.items.keys.WornKey;
import com.shatteredpixel.shatteredpixeldungeon.items.potions.Potion;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.Scroll;
import com.shatteredpixel.shatteredpixeldungeon.items.wands.Wand;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.SpiritBow;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.melee.MeleeWeapon;
import com.shatteredpixel.shatteredpixeldungeon.items.weapon.missiles.MissileWeapon;
import com.shatteredpixel.shatteredpixeldungeon.journal.Notes;
import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition;
import com.shatteredpixel.shatteredpixeldungeon.levels.rooms.special.SentryRoom;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica;
import com.watabou.utils.PathFinder;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * What a hero knows when it is their turn. The bot decides with this alone, so it doesn't cheat: the seen part
 * of the map, enemies in sight, items as far as they are identified. The same as Env.observe() of the simulator
 * the bot is trained with, the two have to be changed together.
 */
class BotSight {

	static class HeroInfo {
		int pos, hp, ht, lvl, hunger, shield, str, cls, food, room;
		//a berserker whose rage is complete
		boolean rage;
		java.util.Set<String> states;
		boolean downed;
		//turns until they can be revived again
		int wait;
	}

	static class EnemyInfo {
		int id, pos, hp, ht;
		boolean immune, seen, line, boss, asleep, champion;
		//the person fights it, only for piranhas
		boolean fought;
		java.util.Set<String> states;
		String name, type;
	}

	static class ItemInfo {
		int id, n, tier, str, value, level;
		String name, kind;
		boolean known, worn, cursed;
	}

	//something on the floor
	static class HeapInfo {
		int id;
		String name, kind, title;
		//closed: a chest, a tomb and the like. common: belongs to both heroes anyway
		boolean closed, common;
	}

	static class ShopInfo {
		int pos, tier, price;
		String name, kind;
	}

	final float turns;
	final int depth, strength, stairs, exit, width, purse, keeper;
	final boolean locked;
	final HeroInfo me, partner;
	final int index;
	//the cell to go to if the hero stands in gas, fire or the like, else -1
	final int leave;
	//whether there are cells the bot walks around, which the game would walk through
	final boolean closed;
	//per cell: ? unknown, . walkable, # blocked
	final char[] map;
	//what is special about a cell, see ground()
	final char[] ground;
	//a dead end to search in is close by, see BotBrain.deadEnd()
	boolean deadEnd;
	final ArrayList<EnemyInfo> enemies = new ArrayList<>();
	final ArrayList<Integer> heaps = new ArrayList<>();
	//the same by cell, without locked doors, and the ids of what the partner carries
	final java.util.HashMap<Integer, HeapInfo> things = new java.util.HashMap<>();
	final java.util.HashSet<Integer> partners = new java.util.HashSet<>();
	//shopkeepers and the like
	final ArrayList<Integer> npcs = new ArrayList<>();
	final ArrayList<ShopInfo> shop = new ArrayList<>();
	final ArrayList<ItemInfo> items = new ArrayList<>();

	BotSight( Hero hero ){
		depth = Dungeon.depth;
		locked = Dungeon.level.locked;
		purse = Dungeon.gold;
		turns = Statistics.duration + Actor.now();
		strength = BalanceParam.MOB_STRENGTH.get();
		stairs = BalanceParam.STAIRS_DISTANCE.get();
		width = Dungeon.level.width();
		index = Party.indexOf( hero );
		me = info( hero );
		partner = info( Party.partnerOf( hero ) );

		LevelTransition down = Dungeon.level.getTransition( LevelTransition.Type.REGULAR_EXIT );
		int cell = down != null ? down.cell() : -1;
		exit = cell >= 0 && (Dungeon.level.visited[cell] || Dungeon.level.mapped[cell]) && exitUsable( cell ) ? cell : -1;

		map = new char[Dungeon.level.length()];
		boolean[] danger = danger( hero );
		leave = leave( hero );
		closed = closed( danger );
		for (int i = 0; i < map.length; i++){
			if (!Dungeon.level.visited[i] && !Dungeon.level.mapped[i]) map[i] = '?';
			else map[i] = Dungeon.level.passable[i] && !danger[i] ? '.' : '#';
		}

		ground = ground();

		for (Mob m : Dungeon.level.mobs){
			//(places are changed with a mirror image)
			if (m instanceof NPC && m.alignment != Char.Alignment.ALLY && Dungeon.level.heroFOV[m.pos]) npcs.add( m.pos );
			if (m.alignment != Char.Alignment.ENEMY || !m.isAlive() || harmless( m )
					//the game shows the way to a pylon which protects the boss
					|| (!Dungeon.level.heroFOV[m.pos] && !(m instanceof Pylon))) continue;
			EnemyInfo e = new EnemyInfo();
			e.id = m.id();
			e.name = m.name();
			e.type = m.getClass().getSimpleName();
			e.pos = m.pos;
			e.hp = m.HP;
			e.ht = m.HT;
			e.boss = Char.hasProp( m, Char.Property.BOSS );
			e.asleep = m.state == m.SLEEPING;
			e.champion = !m.buffs( ChampionEnemy.class ).isEmpty();
			e.states = states( m );
			e.fought = m instanceof Piranha && fought( hero, m );
			e.immune = m.isInvulnerable( Hero.class );
			//the partner may see enemies this hero can't: they can only be approached
			e.seen = hero.fieldOfView != null && hero.fieldOfView[m.pos];
			e.line = new Ballistica( hero.pos, m.pos, Ballistica.PROJECTILE ).collisionPos == m.pos;
			enemies.add( e );
		}

		for (Heap heap : Dungeon.level.heaps.valueList()){
			if (heap.seen && canOpen( heap ) && !danger[heap.pos]){
				heaps.add( heap.pos );
				HeapInfo h = new HeapInfo();
				h.closed = heap.type != Heap.Type.HEAP || heap.isEmpty();
				if (!h.closed){
					Item i = heap.peek();
					h.id = i.itemId();
					h.name = i.getClass().getSimpleName();
					h.kind = kind( i );
					h.title = i.name();
					h.common = i instanceof Gold || i instanceof Key || i instanceof EnergyCrystal || i instanceof DocumentPage || i instanceof Guidebook;
				}
				things.put( heap.pos, h );
			}
			if (heap.seen && heap.type == Heap.Type.FOR_SALE && heap.size() == 1){
				Item i = heap.peek();
				ShopInfo s = new ShopInfo();
				s.pos = heap.pos;
				s.name = i.getClass().getSimpleName();
				s.kind = kind( i );
				s.tier = i instanceof Armor ? ((Armor) i).tier : 0;
				s.price = Shopkeeper.sellPrice( i );
				shop.add( s );
			}
		}
		//locked doors count as something to fetch as long as there is a key for them
		if (Notes.keyCount( new IronKey( Dungeon.depth ) ) > 0){
			for (int i = 0; i < map.length; i++){
				if (Dungeon.level.map[i] == Terrain.LOCKED_DOOR && Dungeon.level.visited[i]) heaps.add( i );
			}
		}
		Shopkeeper k = keeper();
		keeper = k == null ? -1 : k.pos;

		for (Item i : Party.partnerOf( hero ).belongings) partners.add( i.itemId() );
		for (Item i : hero.belongings){
			ItemInfo info = new ItemInfo();
			info.id = i.itemId();
			//a hero can't tell what an unknown potion or scroll is
			boolean hidden = (i instanceof Potion || i instanceof Scroll) && !i.isIdentified();
			info.name = hidden ? "?" : i.getClass().getSimpleName();
			info.kind = kind( i );
			info.n = amount( i );
			info.known = i.isIdentified();
			info.worn = i.isEquipped( hero );
			info.cursed = i.cursed && i.cursedKnown;
			info.tier = i instanceof Armor ? ((Armor) i).tier : i instanceof MeleeWeapon ? ((MeleeWeapon) i).tier : 0;
			info.str = i instanceof Armor ? ((Armor) i).STRReq() : i instanceof MeleeWeapon ? ((MeleeWeapon) i).STRReq() : 0;
			info.level = i.visiblyUpgraded();
			info.value = Shopkeeper.canSell( i ) ? i.value() : 0;
			items.add( info );
		}
	}

	private static HeroInfo info( Hero h ){
		HeroInfo i = new HeroInfo();
		i.pos = h.pos;
		i.hp = h.HP;
		i.ht = h.HT;
		i.lvl = h.lvl;
		Hunger hunger = h.buff( Hunger.class );
		i.hunger = hunger != null ? hunger.hunger() : 0;
		i.shield = h.shielding();
		i.rage = ActionIndicator.actionOf( h ) instanceof Berserk;
		i.states = states( h );
		i.str = h.STR();
		i.cls = h.heroClass.ordinal();
		i.downed = h.isDowned();
		i.wait = ReviveCooldown.turns( h );
		for (Item item : h.belongings) if (edible( item )) i.food += item.quantity();
		i.room = h.belongings.backpack.capacity() - h.belongings.backpack.items.size();
		return i;
	}

	int distance( int a, int b ){
		return Math.max( Math.abs( a % width - b % width ), Math.abs( a / width - b / width ) );
	}

	int known(){
		int n = 0;
		for (char c : map) if (c != '?') n++;
		return n;
	}

	//the way down is only known as one if it can be used: no boss alive, and the key found
	private static boolean exitUsable( int cell ){
		if (Dungeon.level.locked) return false;
		switch (Dungeon.level.map[cell]){
			case Terrain.EXIT: case Terrain.UNLOCKED_EXIT: return true;
			case Terrain.LOCKED_EXIT: return Notes.keyCount( new WornKey( Dungeon.depth ) ) > 0;
			default: return Dungeon.level.passable[cell];
		}
	}

	private static boolean canOpen( Heap heap ){
		//Tengu's things can't be picked up
		if (heap.peek() instanceof Tengu.BombAbility.BombItem || heap.peek() instanceof Tengu.ShockerAbility.ShockerItem) return false;
		switch (heap.type){
			case FOR_SALE: return false;
			//wraiths come out of a tomb: too much for beginners
			case TOMB: return Party.heroes.get( 0 ).lvl >= 6;
			case LOCKED_CHEST: return Notes.keyCount( new GoldenKey( Dungeon.depth ) ) > 0;
			case CRYSTAL_CHEST: return Notes.keyCount( new CrystalKey( Dungeon.depth ) ) > 0;
			default: return true;
		}
	}

	static Shopkeeper keeper(){
		for (Mob m : Dungeon.level.mobs){
			if (m instanceof Shopkeeper && Dungeon.level.visited[m.pos]) return (Shopkeeper) m;
		}
		return null;
	}

	//for the log
	String dangers(){
		StringBuilder s = new StringBuilder();
		for (EnemyInfo e : enemies) s.append( ' ' ).append( e.type ).append( '@' ).append( e.pos );
		return s.toString();
	}

	//a raw blandfruit has to be cooked first
	private static boolean edible( Item i ){
		return i instanceof Food && !(i instanceof Blandfruit && ((Blandfruit) i).potionAttrib == null);
	}

	private static String kind( Item i ){
		if (i instanceof Potion) return "potion";
		if (i instanceof Scroll) return "scroll";
		if (i instanceof Armor) return "armor";
		if (i instanceof SpiritBow) return "bow";
		if (i instanceof MissileWeapon) return "missile";
		if (i instanceof MeleeWeapon) return "weapon";
		if (i instanceof Wand) return "wand";
		if (i instanceof Ring) return "ring";
		if (i instanceof Artifact) return "artifact";
		if (i instanceof Waterskin) return "waterskin";
		if (edible( i )) return "food";
		return "";
	}

	//what can be used of an item: charges (as far as the hero knows them), drops of dew, or the quantity
	private static int amount( Item i ){
		if (i instanceof Waterskin) return ((Waterskin) i).volume();
		if (i instanceof MagesStaff) return ((MagesStaff) i).seemsEmpty() ? 0 : 1;
		if (i instanceof Wand) return ((Wand) i).seemsEmpty() ? 0 : ((Wand) i).curChargeKnown ? ((Wand) i).curCharges : 1;
		return i.quantity();
	}

	private static final List<Class<? extends Blob>> GASES = Arrays.asList(
			ToxicGas.class, CorrosiveGas.class, ParalyticGas.class, ConfusionGas.class, StenchGas.class );
	private static final List<Class<? extends Blob>> FIRES = Arrays.asList(
			Fire.class, Inferno.class, Freezing.class, Blizzard.class, Electricity.class, GooWarn.class,
			Tengu.FireAbility.FireBlob.class );

	//per cell: ? unknown, f fire and other harm in sight, g gas in sight, t known trap, w water, h tall grass, d door.
	//Hidden traps and doors look like any other cell
	static char[] ground(){
		char[] ground = new char[Dungeon.level.length()];
		for (int i = 0; i < ground.length; i++){
			if (!Dungeon.level.visited[i] && !Dungeon.level.mapped[i]) ground[i] = '?';
			else switch (Dungeon.level.map[i]){
				case Terrain.TRAP: ground[i] = 't'; break;
				case Terrain.WATER: ground[i] = 'w'; break;
				case Terrain.HIGH_GRASS: case Terrain.FURROWED_GRASS: ground[i] = 'h'; break;
				case Terrain.DOOR: case Terrain.OPEN_DOOR: case Terrain.LOCKED_DOOR: case Terrain.CRYSTAL_DOOR:
				case Terrain.HERO_LKD_DR: ground[i] = 'd'; break;
				default: ground[i] = '.';
			}
		}
		spread( ground, GASES, 'g' );
		spread( ground, FIRES, 'f' );
		return ground;
	}

	private static void spread( char[] ground, List<Class<? extends Blob>> types, char sign ){
		for (Class<? extends Blob> type : types){
			Blob blob = Dungeon.level.blobs.get( type );
			if (blob == null || blob.volume == 0 || blob.cur == null) continue;
			for (int i = 0; i < ground.length; i++) if (blob.cur[i] > 0 && Dungeon.level.heroFOV[i]) ground[i] = sign;
		}
	}

	//what the game shows as the state of a hero or an enemy
	static java.util.Set<String> states( Char c ){
		java.util.Set<String> states = new java.util.TreeSet<>();
		for (Buff b : c.buffs()) if (b.icon() != BuffIndicator.NONE) states.add( b.getClass().getSimpleName() );
		return states;
	}

	//cells a player can see to be dangerous: the pool of a piranha, the field of fire of a sentry, gas, fire, and
	//what the bosses announce
	private static class Field {
		final boolean[] cells = new boolean[Dungeon.level.length()];
		//it passes by itself: better to wait, even if the partner lies in there
		boolean passes;
		//no reason to walk around it, but not a place to stay: where a piranha can bite
		boolean edge;
	}

	//where gas was seen last, and when: behind a closed door it is still there
	private static com.shatteredpixel.shatteredpixeldungeon.levels.Level smelled;
	private static final java.util.HashMap<Integer, Float> smell = new java.util.HashMap<>();
	private static final int FORGET = 100;

	//true while the bot plays with a person
	static boolean withPerson = false;

	//a person who fights a piranha gets help, as long as the bot is well enough
	private static boolean fought( Hero me, Mob m ){
		Hero partner = Party.partnerOf( me );
		return withPerson && partner != null && !partner.isDowned() && 2 * me.HP >= me.HT && Dungeon.level.distance( partner.pos, m.pos ) <= 1;
	}

	/** who only fights when somebody attacks them or comes close: they are left alone */
	static boolean harmless( Mob m ){
		if (m instanceof Statue) return m.state == m.PASSIVE;
		if (m instanceof RotLasher){
			for (Hero h : Party.heroes) if (Dungeon.level.distance( h.pos, m.pos ) <= 1) return false;
			return true;
		}
		if (m instanceof Piranha){
			//it can't leave the water
			for (Hero h : Party.heroes) if (!h.isDowned() && Dungeon.level.distance( h.pos, m.pos ) <= 2) return false;
			return true;
		}
		return m instanceof RotHeart;
	}

	private static ArrayList<Field> fields( Hero me ){
		ArrayList<Field> fields = new ArrayList<>();
		for (Mob m : Dungeon.level.mobs){
			if (!Dungeon.level.visited[m.pos]) continue;
			//a piranha can't leave the water
			if (m instanceof Piranha){
				fields.add( flood( m.pos, true ) );
				if (Dungeon.level.heroFOV[m.pos] && !fought( me, m )){
					Field bank = around( m.pos, 1 );
					bank.edge = true;
					fields.add( bank );
				}
			}
			//they stay where they are and hit whoever comes close
			if (m instanceof RotLasher || m instanceof RotHeart) fields.add( around( m.pos, 1 ) );
			if (m instanceof SentryRoom.Sentry) fields.add( flood( m.pos, false ) );
			for (Tengu.BombAbility bomb : m.buffs( Tengu.BombAbility.class )){
				if (bomb.bombPos < 0) continue;
				Field f = around( bomb.bombPos, 2 );
				f.passes = true;
				fields.add( f );
			}
			//its strong attack is announced two turns before and reaches two cells: whoever runs away at once escapes.
			//It costs many attacks, so only who would probably be knocked out does
			if (m instanceof Goo && ((Goo) m).charging() && me.HP <= ((Goo) m).strong()){
				Field f = around( m.pos, 2 );
				f.passes = true;
				fields.add( f );
			}
			//its lightning strikes other cells every turn, but always around the same place
			for (Tengu.ShockerAbility shocker : m.buffs( Tengu.ShockerAbility.class )) fields.add( around( shocker.shockerPos, 1 ) );
		}
		for (Class<? extends Blob> type : FIRES) if (!me.isImmune( type )){
			Field f = new Field();
			f.passes = true;
			if (spread( f.cells, type )) fields.add( f );
		}
		if (smelled != Dungeon.level) smell.clear();
		smelled = Dungeon.level;
		float now = Statistics.duration + Actor.now();
		for (Class<? extends Blob> type : GASES) if (type != ToxicGas.class && !me.isImmune( type )){
			Field f = new Field();
			f.passes = true;
			if (spread( f.cells, type )) fields.add( f );
		}
		Field toxic = new Field();
		spread( toxic.cells, ToxicGas.class );
		for (int i = 0; i < toxic.cells.length; i++){
			if (toxic.cells[i]) smell.put( i, now );
			else if (Dungeon.level.heroFOV[i]) smell.remove( i );
			else {
				Float last = smell.get( i );
				toxic.cells[i] = last != null && now - last < FORGET;
			}
		}
		if (!smell.isEmpty() && !me.isImmune( ToxicGas.class )) fields.add( toxic );
		return fields;
	}

	private static Field around( int center, int reach ){
		Field f = new Field();
		int w = Dungeon.level.width();
		for (int i = 0; i < f.cells.length; i++){
			f.cells[i] = Math.max( Math.abs( i % w - center % w ), Math.abs( i / w - center / w ) ) <= reach;
		}
		return f;
	}

	private static boolean spread( boolean[] cells, Class<? extends Blob> type ){
		Blob blob = Dungeon.level.blobs.get( type );
		if (blob == null || blob.volume == 0 || blob.cur == null) return false;
		for (int i = 0; i < cells.length; i++) cells[i] = blob.cur[i] > 0 && Dungeon.level.heroFOV[i];
		return true;
	}

	//the water around a piranha, or the special floor around a sentry
	private static Field flood( int start, boolean water ){
		Field f = new Field();
		ArrayDeque<Integer> todo = new ArrayDeque<>();
		todo.add( start );
		while (!todo.isEmpty()){
			int from = todo.poll();
			for (int n : PathFinder.NEIGHBOURS8){
				int c = from + n;
				if (c < 0 || c >= f.cells.length || f.cells[c]) continue;
				int t = Dungeon.level.map[c];
				if (water ? !Dungeon.level.water[c] : t != Terrain.EMPTY_SP && t != Terrain.STATUE_SP) continue;
				f.cells[c] = true;
				todo.add( c );
			}
		}
		return f;
	}

	static boolean closed( boolean[] danger ){
		for (int i = 0; i < danger.length; i++) if (danger[i] && Dungeon.level.passable[i]) return true;
		return false;
	}

	//cells the bot walks around. To get the partner out of gas or water it goes in as long as it is healthy itself.
	//A field the hero stands in isn't closed, see leave()
	static boolean[] danger( Hero me ){
		boolean[] danger = new boolean[Dungeon.level.length()];
		boolean rescue = Party.partnerOf( me ).isDowned() && me.HP >= 0.7f * me.HT;
		for (Field f : fields( me )){
			if (f.edge || f.cells[me.pos] || rescue && !f.passes) continue;
			for (int i = 0; i < danger.length; i++) danger[i] |= f.cells[i];
		}
		return danger;
	}

	//the way out for a hero who stands in one of these fields: the nearest known cell outside, better not right
	//beside it. -1 if there is nothing to leave, or as long as the hero can help the partner in there
	static int leave( Hero me ){
		ArrayList<Field> fields = fields( me );
		boolean inside = false, passes = false;
		for (Field f : fields) if (f.cells[me.pos]){
			inside = true;
			passes |= f.passes;
		}
		//water puts out the fire on a hero and washes off caustic ooze, if it is near enough to be worth the way
		int far = me.flying ? 0 : me.buff( Ooze.class ) != null ? 10 : me.buff( Burning.class ) != null ? 5 : 0;
		boolean swim = far > 0;
		if (!swim && (!inside || !passes && Party.partnerOf( me ).isDowned() && me.HP >= 0.4f * me.HT)) return -1;
		boolean[] danger = new boolean[Dungeon.level.length()];
		for (Field f : fields) for (int i = 0; i < danger.length; i++) danger[i] |= f.cells[i];
		int[] steps = new int[danger.length];
		ArrayDeque<Integer> todo = new ArrayDeque<>();
		todo.add( me.pos );
		steps[me.pos] = 1;
		int best = -1, least = Integer.MAX_VALUE;
		while (!todo.isEmpty()){
			int from = todo.poll();
			if (swim){
				if (steps[from] > far) swim = false;
				else if (Dungeon.level.water[from] && !danger[from]) return from;
			}
			if (!swim && (!inside || steps[from] >= least)) break;
			if (inside && !danger[from]){
				int price = steps[from];
				for (int n : PathFinder.NEIGHBOURS8) if (danger[from + n]){
					price += 2;
					break;
				}
				if (price < least){
					least = price;
					best = from;
				}
			}
			for (int n : PathFinder.NEIGHBOURS8){
				int c = from + n;
				if (c < 0 || c >= danger.length || steps[c] > 0 || !Dungeon.level.passable[c]
						|| !Dungeon.level.visited[c] && !Dungeon.level.mapped[c] || Actor.findChar( c ) != null) continue;
				steps[c] = steps[from] + 1;
				todo.add( c );
			}
		}
		return best;
	}
}
