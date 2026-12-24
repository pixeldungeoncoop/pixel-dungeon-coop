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

import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * The bot's decisions: finds the ways, does the chores which need no decision, and lets the trained net choose
 * between what is left. A port of agent.py of the simulator the net is trained with; the numbers and options the
 * net gets have to stay exactly the same there and here.
 *
 * With a person as the partner (companion) some things are different from the training: the person leads. The bot
 * stays near them, doesn't take the stairs or spend the shared gold by itself, and rolls a die for every item it
 * finds: it takes one half and leaves the other to the person (see mine()).
 *
 * Moves are short texts: "cell N", "rest", "sleep", "search", "item ID ACTION", "aim ID ACTION CELL", "wear ID",
 * "give ID", "sell ID", "buy CELL".
 */
class BotBrain {

	//the last three came later, see features()
	static final String[] OPTIONS = { "attack", "shoot", "loot", "exit", "explore", "partner", "retreat", "rest",
			"search", "drink", "quaff", "read", "equip", "eat" , "hurl", "cast", "flee" };
	private static final int OLD_OPTIONS = OPTIONS.length - 3;
	//what the net is told by name, in the order of the simulator's agent.py
	private static final List<String> TYPES = Arrays.asList( (
			"Acidic Albino AllyNewBornElemental ArmoredBrute ArmoredStatue Bandit Bat Bee BellJelly "
			+ "BlueShaman BrightFist Brute BurningFist CausticSlime ChaosElemental Crab CrystalGuardian "
			+ "CrystalMimic CrystalSpire CrystalWisp DKGhoul DKGolem DKMonk DKWarlock DarkFist DemonSpawner "
			+ "DustWraith DwarfKing EbonyMimic Elemental Eye FetidRat FireElemental FrostElemental "
			+ "FungalCore FungalSentry FungalSpinner Ghoul Gnoll GnollExile GnollGeomancer GnollGuard "
			+ "GnollSapper GnollTrickster GoldenMimic Golem Goo GreatCrab Guard HermitCrab Larva Mimic Monk "
			+ "NecroSkeleton Necromancer NewbornFireElemental PearlClam PhantomPiranha Piranha PurpleShaman "
			+ "Pylon Rat RedShaman RipperDemon RotHeart RotLasher RottingFist RustedFist Scorpio Senior "
			+ "Shaman ShockElemental SiltShepherd Skeleton Slime Snake SoiledFist SpectralNecromancer "
			+ "Spinner Statue Succubus Swarm Tengu Thief TideCrab TormentedSpirit VaultBossElemental "
			+ "VaultElemental VaultGhoul VaultGolem VaultRat VaultShaman VaultSkeleton Warlock Wraith "
			+ "YogDzewa YogEye YogFist YogRipper YogScorpio").split( " " ) );
	private static final List<String> POTIONS = Arrays.asList( (
			"Experience Frost Haste Healing Invisibility Levitation LiquidFlame MindVision ParalyticGas "
			+ "Purity Strength ToxicGas Cleansing CorrosiveGas DivineInspiration DragonsBreath EarthenArmor "
			+ "MagicalSight Mastery Shielding ShroudingFog SnapFreeze Stamina StormClouds").split( " " ) );
	private static final List<String> SCROLLS = Arrays.asList( (
			"Identify Lullaby MagicMapping MirrorImage Rage Recharging RemoveCurse Retribution "
			+ "Teleportation Terror Transmutation Upgrade AntiMagic Challenge Divination Dread Enchantment "
			+ "Foresight Metamorphosis MysticalEnergy Passage PrismaticImage PsionicBlast SirensSong").split( " " ) );
	//known items for a fight: thrown at an enemy who is far enough away, read, or used to get away
	private static final List<String> HURL = Arrays.asList( "PotionOfLiquidFlame", "PotionOfToxicGas", "PotionOfParalyticGas",
			"PotionOfFrost", "PotionOfCorrosiveGas", "PotionOfSnapFreeze" );
	private static final List<String> CAST = Arrays.asList( "ScrollOfTerror", "ScrollOfDread", "ScrollOfMirrorImage",
			"ScrollOfPrismaticImage", "ScrollOfRetribution", "ScrollOfPsionicBlast" );
	//wands which don't hurt an enemy they are pointed at
	private static final List<String> NO_WEAPON = Arrays.asList( "WandOfRegrowth" );
	private static final List<String> FLEE = Arrays.asList( "ScrollOfTeleportation", "PotionOfInvisibility",
			"PotionOfHaste", "PotionOfStamina" );
	private static final int CLASSES = 6;
	private static final int ENEMIES = 3;
	//what a hero or enemy can suffer from or enjoy
	private static final List<String> STATES = Arrays.asList( (
			"Poison Burning Bleeding Paralysis Frost Chill Slow Roots Cripple "
			+ "Ooze Corrosion Weakness Vulnerable Hex Daze Blindness Vertigo Charm "
			+ "Terror Dread Amok MagicalSleep Drowsy Degrade MagicImmune Haste Adrenaline "
			+ "Invisibility Levitation Barkskin Bless Healing Stamina Doom").split( " " ) );
	private static final int LOOK_BACK = 4;
	static final int FEATURES = 30 + 5 * ENEMIES + 8 + OPTIONS.length + 2 * CLASSES
			+ 2 * (TYPES.size() + 1) + POTIONS.size() + SCROLLS.size() + 2
			//later still: rage, upgrades, states, sleeping and champion enemies, what happened before
			+ 2 + 4 + 3 * STATES.size() + 2 * ENEMIES + 2 * OPTIONS.length + 6;

	//identified potions and scrolls which are worth using at any time
	private static final Set<String> GOOD = new HashSet<>( Arrays.asList( "PotionOfStrength", "PotionOfExperience",
			"ScrollOfUpgrade", "ScrollOfRemoveCurse", "ScrollOfIdentify", "ScrollOfMagicMapping", "ScrollOfRecharging" ) );
	//worth buying
	private static final Set<String> WANTED = new HashSet<>( GOOD );
	static { WANTED.addAll( Arrays.asList( "PotionOfHealing", "Ankh", "Food", "Pasty", "SmallRation" ) ); }

	//how far from their partner the companion still looks for things, and when it comes back to them
	private static final int LEASH = 6, FOLLOW = 8, CLOSE = 3;
	//whether it is on its way back: it doesn't turn round for something else until it is close
	private boolean following = false;

	/** the options and the numbers for the net */
	static class Choice {
		float[] features;
		//option -> move
		Map<String, String> moves;
	}

	private final boolean companion;

	//what the bot remembers about the floor: goals which led nowhere, and when it was entered
	private int depth = 0;
	private boolean locked = false;
	private float cleared;
	float arrived;
	private final Set<Integer> givenUp = new HashSet<>();
	private final Set<Integer> dropped = new HashSet<>();
	private final Map<String, Integer> tried = new HashMap<>();
	private final Map<Integer, Integer> searched = new HashMap<>();
	//cells between two searches
	private int gap = 4;
	//when the bot changed places with the partner
	float swapped = -100;
	//moves without any effect -> time until which they aren't made again
	private final Map<String, Float> futile = new HashMap<>();

	//the last move and the situation it was made in
	private String lastName, lastMove;
	private int lastPos;
	private String lastSituation;
	//the last choices between the options, and how everyone was then
	final ArrayList<String> choices = new ArrayList<>();
	final ArrayList<double[]> healths = new ArrayList<>();

	//items on the floor by id: whether the die gave them to the bot. Rolled once, so that it can't try again
	private final Map<Integer, Boolean> rolled = new HashMap<>();
	private final Random die = new Random();
	//ids of what the person has carried: what they put down stays where it is
	private final Set<Integer> theirs = new HashSet<>();
	//which of the two items for the subclass and the armor ability is the bot's
	private final Map<String, Integer> chosen = new HashMap<>();
	//the missiles the bot throws are its own
	private final Set<String> thrown = new HashSet<>();
	//the last roll, for the chat: the item, and who got it
	String rolledFor;
	boolean won;

	//the cell the partner has pointed at, -1 if none
	volatile int called = -1;
	//the enemy the partner has pointed at (its id), -1 if none
	volatile int prey = -1;
	//true if the bot waits here because it wants to recover
	boolean recovers;
	//where it was called to it stays until then
	private float stay = -1;
	//true if the bot has nothing left to do here but to follow
	boolean idle;

	BotBrain( boolean companion ){
		this.companion = companion;
	}

	/** the name of what the bot does next, and the move */
	//ways which would end on something that is left to the person
	private String[] spare( BotSight s, String[] todo ){
		if (todo[1].startsWith( "aim " ) && todo[1].contains( " THROW " )){
			for (BotSight.ItemInfo i : s.items) if (i.kind.equals( "missile" ) && todo[1].startsWith( "aim " + i.id + " " )) thrown.add( i.name );
		}
		if (!todo[1].startsWith( "cell " ) || todo[0].equals( "leave" )) return todo;
		int cell = target( todo[1] );
		if (cell == s.partner.pos || !leaves( s, cell )) return todo;
		for (BotSight.EnemyInfo e : s.enemies) if (e.pos == cell) return todo;
		givenUp.add( cell );
		return new String[]{ "rest", "rest" };
	}

	String[] think( BotSight s, BotNet net ){
		remember( s );
		theirs.addAll( s.partners );
		rolledFor = null;
		String[] todo = chore( s );
		if (todo == null){
			Choice choice = options( s );
			String name = net != null ? best( net.rate( view( s ), choice.features ), choice.moves ) : rule( s, choice.moves );
			todo = new String[]{ name, choice.moves.get( name ) };
			choices.add( name );
			healths.add( health( s ) );
			if (choices.size() > LOOK_BACK){
				choices.remove( 0 );
				healths.remove( 0 );
			}
		}
		if (companion) todo = spare( s, todo );
		recovers = todo[0].equals( "rest" ) && s.enemies.isEmpty() && !s.partner.downed && !s.locked
				&& s.me.hunger < 450 && s.me.hp < healthy( s ) * s.me.ht;
		if (!s.partner.downed && todo[1].equals( "cell " + s.partner.pos )) swapped = s.turns;
		lastName = todo[0];
		lastMove = todo[1];
		lastPos = s.me.pos;
		lastSituation = situation( s );
		return todo;
	}

	//how the hero, the partner (parts of 1) and the enemies in sight are
	private static double[] health( BotSight s ){
		int enemies = 0;
		for (BotSight.EnemyInfo e : s.enemies) enemies += e.hp;
		return new double[]{ s.me.hp / (double) Math.max( 1, s.me.ht ), s.partner.hp / (double) Math.max( 1, s.partner.ht ), enemies / 100.0 };
	}

	private static String situation( BotSight s ){
		int health = 0;
		for (BotSight.EnemyInfo e : s.enemies) health += e.hp;
		return s.turns + " " + s.me.pos + " " + health + " " + s.heaps.size();
	}

	private static int count( Map<String, Integer> map, String key ){
		Integer n = map.get( key );
		return n == null ? 0 : n;
	}

	private static int add( Map<String, Integer> map, String key ){
		int n = count( map, key ) + 1;
		map.put( key, n );
		return n;
	}

	private static int target( String move ){
		return Integer.parseInt( move.substring( move.lastIndexOf( ' ' ) + 1 ) );
	}

	//what came of the last move
	void remember( BotSight s ){
		if (lastMove != null){
			boolean effect = !situation( s ).equals( lastSituation );
			if (lastMove.equals( "search" )){
				Integer n = searched.get( lastPos );
				searched.put( lastPos, n == null ? 1 : n + 1 );
			}
			if (lastName.equals( "drop" )) dropped.add( lastPos );
			if (lastName.equals( "loot" ) || lastName.equals( "explore" )){
				int n = add( tried, lastPos + " " + lastMove );
				if (n > 2 || n > 1 && s.me.pos == lastPos) givenUp.add( target( lastMove ) );
				//looked around here, whatever is still unknown
				if (lastName.equals( "explore" ) && s.me.pos == target( lastMove )) givenUp.add( s.me.pos );
			}
			//(e.g. a scroll against curses while nothing is cursed: tried again much later)
			if (!effect) futile.put( lastMove, s.turns + (companion && lastName.equals( "upgrade" ) ? 200 : 10) );
			lastMove = null;
		}
		//a boss floor is rebuilt when the fight starts and ends
		if (s.depth != depth || s.locked != locked){
			if (s.depth != depth) called = prey = -1;
			stay = -1;
			depth = s.depth;
			locked = s.locked;
			cleared = arrived = s.turns;
			givenUp.clear();
			dropped.clear();
			tried.clear();
			searched.clear();
			gap = 4;
			swapped = -100;
			futile.clear();
		}
	}

	private boolean possible( BotSight s, String move ){
		Float until = futile.get( move );
		return until == null || until <= s.turns;
	}

	//goal, the cell before it, steps
	private static final int GOAL = 0, BEFORE = 1, STEPS = 2;

	/** One search over the known map: the nearest goal of each name. "explore" is the nearest known cell next to an
	 *  unknown one. What has been given up counts for loot and exploring. */
	private Map<String, int[]> search( BotSight s, Map<String, List<Integer>> goals ){
		int w = s.width, start = s.me.pos;
		char[] m = s.map;
		Map<Integer, List<String>> names = new HashMap<>();
		Set<String> wanted = new HashSet<>( Collections.singleton( "explore" ) );
		for (Map.Entry<String, List<Integer>> e : goals.entrySet()){
			for (int cell : e.getValue()){
				if (cell == start || e.getKey().equals( "loot" ) && givenUp.contains( cell )) continue;
				List<String> here = names.get( cell );
				if (here == null) names.put( cell, here = new ArrayList<>() );
				here.add( e.getKey() );
				wanted.add( e.getKey() );
			}
		}
		int[] around = { -w, -1, 1, w, -w - 1, -w + 1, w - 1, w + 1 };
		int[] before = new int[m.length], steps = new int[m.length];
		Arrays.fill( before, -1 );
		before[start] = start;
		//walking into somebody means talking to them, that is up to the person
		if (companion) for (int cell : s.npcs) if (!names.containsKey( cell )) before[cell] = cell;
		Map<String, int[]> found = new HashMap<>();
		ArrayDeque<Integer> queue = new ArrayDeque<>();
		queue.add( start );
		while (!queue.isEmpty() && found.size() < wanted.size()){
			int cell = queue.poll();
			List<String> here = names.get( cell );
			if (here != null) for (String name : here){
				if (!found.containsKey( name )) found.put( name, new int[]{ cell, before[cell], steps[cell] } );
			}
			//e.g. a locked door or exit: a goal, but no way through
			if (m[cell] != '.' && cell != start) continue;
			if (!found.containsKey( "explore" ) && cell != start && !givenUp.contains( cell )
					&& (unknown( m, cell - 1 ) || unknown( m, cell + 1 ) || unknown( m, cell - w ) || unknown( m, cell + w ))){
				found.put( "explore", new int[]{ cell, before[cell], steps[cell] } );
			}
			for (int d : around){
				int n = cell + d;
				if (n < 0 || n >= m.length || before[n] != -1 || m[n] != '.' && !names.containsKey( n )) continue;
				before[n] = cell;
				steps[n] = steps[cell] + 1;
				queue.add( n );
			}
		}
		return found;
	}

	private static boolean unknown( char[] m, int cell ){
		return cell >= 0 && cell < m.length && m[cell] == '?';
	}

	private int[] way( BotSight s, int cell ){
		return search( s, Collections.singletonMap( "partner", Collections.singletonList( cell ) ) ).get( "partner" );
	}

	/** where to look for hidden doors next: the nearest dead end, else the nearest cell, away from earlier searches */
	private int searchPlace( BotSight s ){
		int start = s.me.pos, w = s.width;
		List<Integer> done = new ArrayList<>();
		boolean near = false;
		for (Map.Entry<Integer, Integer> e : searched.entrySet()){
			//searching once finds everything within two cells
			done.add( e.getKey() );
			near |= s.distance( e.getKey(), start ) < gap;
		}
		if (!near) return start;
		boolean[] seen = new boolean[s.map.length];
		ArrayDeque<Integer> queue = new ArrayDeque<>();
		seen[start] = true;
		queue.add( start );
		int fallback = -1;
		while (!queue.isEmpty()){
			int cell = queue.poll();
			boolean fresh = true;
			for (int c : done) fresh &= s.distance( cell, c ) >= gap;
			if (fresh){
				int open = 0;
				for (int d : new int[]{ -w, -1, 1, w }) if (walkable( s, cell + d )) open++;
				if (open <= 1) return cell;
				if (fallback == -1) fallback = cell;
			}
			for (int d : new int[]{ -w, -1, 1, w, -w - 1, -w + 1, w - 1, w + 1 }){
				int n = cell + d;
				if (!walkable( s, n ) || seen[n]) continue;
				seen[n] = true;
				queue.add( n );
			}
		}
		return fallback;
	}

	//steps to the end of a corridor, to search there
	private static final int DETOUR = 3;

	/** the nearest end of a corridor within a few steps where nobody has looked for a hidden door yet: a search only
	 * finds what is right beside the hero, but that for certain. The end is left to a partner who is closer, a person
	 * isn't expected to search there, but the bot stays near them */
	private int deadEnd( BotSight s ){
		int start = s.me.pos, w = s.width;
		int[] around = { -w, -1, 1, w, -w - 1, -w + 1, w - 1, w + 1 };
		int[] steps = new int[s.map.length];
		ArrayDeque<Integer> queue = new ArrayDeque<>();
		steps[start] = 1;
		queue.add( start );
		while (!queue.isEmpty()){
			int cell = queue.poll();
			if (cell > w && cell < s.map.length - w - 1 && s.ground[cell] != 'd' && (s.exit < 0 || s.distance( cell, s.exit ) > 1)){
				int beside = 0, open = 0;
				boolean fits = companion ? s.distance( s.partner.pos, cell ) <= LEASH
						: s.distance( s.partner.pos, cell ) >= s.distance( start, cell );
				for (int i = 0; i < 8; i++){
					fits &= s.map[cell + around[i]] != '?';
					if (!walkable( s, cell + around[i] )) continue;
					open++;
					if (i < 4) beside++;
				}
				for (int c : searched.keySet()) fits &= s.distance( cell, c ) >= 2;
				if (fits && beside <= 1 && open <= 2) return cell;
			}
			if (steps[cell] <= DETOUR) for (int d : around){
				int n = cell + d;
				if (!walkable( s, n ) || steps[n] > 0) continue;
				steps[n] = steps[cell] + 1;
				queue.add( n );
			}
		}
		return -1;
	}

	private static boolean walkable( BotSight s, int cell ){
		return cell >= 0 && cell < s.map.length && s.map[cell] == '.';
	}

	/** the known map around the hero, one layer per kind of thing */
	static float[] view( BotSight s ){
		int size = BotNet.VIEW, half = size / 2, w = s.width, h = s.map.length / w;
		int top = s.me.pos / w - half, left = s.me.pos % w - half;
		float[] out = new float[BotNet.CHANNELS * size * size];
		for (int y = 0; y < size; y++){
			for (int x = 0; x < size; x++){
				int row = top + y, col = left + x;
				char c = row < 0 || row >= h || col < 0 || col >= w ? '#' : s.map[row * w + col];
				out[((c == '.' ? 0 : c == '#' ? 1 : 2) * size + y) * size + x] = 1;
				int layer = row < 0 || row >= h || col < 0 || col >= w ? -1 : "fgtwhd".indexOf( s.ground[row * w + col] );
				if (layer >= 0) out[((7 + layer) * size + y) * size + x] = 1;
			}
		}
		for (BotSight.EnemyInfo e : s.enemies) mark( out, 3, e.pos, top, left, w );
		mark( out, 4, s.partner.pos, top, left, w );
		for (int heap : s.heaps) mark( out, 5, heap, top, left, w );
		mark( out, 6, s.exit, top, left, w );
		return out;
	}

	private static void mark( float[] out, int layer, int cell, int top, int left, int w ){
		if (cell < 0) return;
		int row = cell / w - top, col = cell % w - left, size = BotNet.VIEW;
		if (row >= 0 && row < size && col >= 0 && col < size) out[(layer * size + row) * size + col] = 1;
	}

	private static BotSight.ItemInfo item( BotSight s, String kind ){
		for (BotSight.ItemInfo i : s.items) if (i.kind.equals( kind )) return i;
		return null;
	}

	private static BotSight.ItemInfo named( BotSight s, String name ){
		for (BotSight.ItemInfo i : s.items) if (i.name.equals( name )) return i;
		return null;
	}

	/** the moves with items: name of the option -> move */
	private static int fills( BotSight.ItemInfo i ){
		return i.name.equals( "Pasty" ) ? 450 : i.name.equals( "Food" ) ? 300 : 150;
	}

	//what to eat now: nothing which fills more than the hero is hungry, as long as it can wait
	private static BotSight.ItemInfo meal( BotSight s ){
		if (s.me.hunger < 300) return null;
		BotSight.ItemInfo first = null, best = null;
		for (BotSight.ItemInfo i : s.items){
			if (!i.kind.equals( "food" )) continue;
			if (first == null) first = i;
			if (fills( i ) <= s.me.hunger && (best == null || fills( i ) > fills( best ))) best = i;
		}
		return best != null ? best : s.me.hunger >= 400 ? first : null;
	}

	//less than one and a half meals for each hero until they starve
	private static boolean foodIsShort( BotSight s ){
		return 900 - s.me.hunger - s.partner.hunger + 300 * (s.me.food + s.partner.food) < 900;
	}

	//turns after which the heroes leave a floor at the latest, explored or not
	private static final int LONG = 600;

	//the part of their health from which the heroes go on: walking heals as fast as sleeping, and both make hungry
	private static double healthy( BotSight s ){
		return foodIsShort( s ) ? 0.5 : 0.75;
	}

	//how many turns the heroes spend on a floor before they go for the stairs: what the food allows
	private static double patience( BotSight s ){
		double lasts = (900 - s.me.hunger - s.partner.hunger + 300 * (s.me.food + s.partner.food)) / 2.0;
		return Math.max( 250, Math.min( LONG, lasts - 150 ) );
	}

	//whether it is worth using at once: unknown, or good for something now
	private static boolean useful( BotSight s, BotSight.ItemInfo item ){
		if (!item.known) return true;
		if (item.name.equals( "ScrollOfIdentify" )){
			for (BotSight.ItemInfo i : s.items) if (!i.known) return true;
			return false;
		}
		if (item.name.equals( "ScrollOfRemoveCurse" )){
			for (BotSight.ItemInfo i : s.items) if (i.cursed) return true;
			return false;
		}
		return GOOD.contains( item.name );
	}

	private Map<String, String> itemMoves( BotSight s, List<BotSight.EnemyInfo> enemies ){
		Map<String, String> moves = new LinkedHashMap<>();
		double health = s.me.hp / (double) Math.max( 1, s.me.ht );
		BotSight.ItemInfo healing = named( s, "PotionOfHealing" ), skin = null;
		for (BotSight.ItemInfo i : s.items) if (skin == null && i.kind.equals( "waterskin" ) && i.n > 0) skin = i;
		//(not while the last potion still works)
		if (health < 1 && !s.me.states.contains( "Healing" )){
			BotSight.ItemInfo use = healing != null && (health < 0.35 || skin == null) ? healing : skin;
			if (use != null) moves.put( "drink", "item " + use.id + " DRINK" );
		}
		for (String[] kind : new String[][]{ { "quaff", "potion", "DRINK" }, { "read", "scroll", "READ" } }){
			//what is unknown first
			BotSight.ItemInfo use = null;
			for (BotSight.ItemInfo i : s.items){
				if (i.kind.equals( kind[1] ) && useful( s, i ) && (use == null || use.known && !i.known)) use = i;
			}
			if (use != null) moves.put( kind[0], "item " + use.id + " " + kind[2] );
		}
		BotSight.ItemInfo food = meal( s );
		if (food != null) moves.put( "eat", "item " + food.id + " EAT" );

		//better armor or a better weapon the hero is strong enough for
		if (enemies.isEmpty()) for (String kind : new String[]{ "armor", "weapon" }){
			//(something cursed can't be taken off)
			if (wornCursed( s, kind )) continue;
			int worn = wornTier( s, kind );
			BotSight.ItemInfo better = null;
			for (BotSight.ItemInfo i : s.items){
				if (i.kind.equals( kind ) && !i.worn && !i.cursed && i.tier > worn && i.str <= s.me.str + 1
						&& (better == null || i.tier > better.tier)) better = i;
			}
			if (better != null){
				moves.put( "equip", "item " + better.id + " EQUIP" );
				break;
			}
		}
		if (enemies.isEmpty() && !moves.containsKey( "equip" )) for (BotSight.ItemInfo i : s.items){
			if (!i.worn && !i.cursed && slotFree( s, i )){
				moves.put( "equip", "item " + i.id + " EQUIP" );
				break;
			}
		}

		BotSight.EnemyInfo target = null;
		for (BotSight.EnemyInfo e : enemies) if (target == null && e.line && e.seen && !e.immune) target = e;
		if (target != null){
			boolean near = s.distance( s.me.pos, target.pos ) <= 1;
			boolean crowded = s.distance( s.partner.pos, target.pos ) <= 1;
			String shot = null;
			//the staff and wands first. A ward is set up in front of the enemy, fire and lightning also hit who stands beside it
			for (BotSight.ItemInfo i : s.items){
				if (shot != null || !i.kind.equals( "wand" ) && !i.name.equals( "MagesStaff" ) || i.n <= 0 || i.cursed
						|| NO_WEAPON.contains( i.name ) || near && i.name.equals( "WandOfWarding" )
						|| crowded && (i.name.equals( "WandOfFireblast" ) || i.name.equals( "WandOfLightning" ))) continue;
				shot = i.id + " ZAP ";
			}
			if (!near) for (BotSight.ItemInfo i : s.items){
				if (shot != null) break;
				if (i.kind.equals( "missile" )) shot = i.id + " THROW ";
				else if (i.kind.equals( "bow" )) shot = i.id + " SHOOT ";
			}
			if (shot != null) moves.put( "shoot", "aim " + shot + target.pos );
			//gas and fire spread: not beside one of the heroes
			if (s.distance( s.me.pos, target.pos ) >= 3 && s.distance( s.partner.pos, target.pos ) >= 3){
				BotSight.ItemInfo use = first( s, HURL );
				if (use != null) moves.put( "hurl", "aim " + use.id + " THROW " + target.pos );
			}
		}
		boolean seen = false;
		for (BotSight.EnemyInfo e : enemies) seen |= e.seen;
		if (seen){
			BotSight.ItemInfo cast = first( s, CAST ), flee = first( s, FLEE );
			if (cast != null) moves.put( "cast", "item " + cast.id + " READ" );
			if (flee != null) moves.put( "flee", "item " + flee.id + (flee.kind.equals( "scroll" ) ? " READ" : " DRINK") );
		}
		return moves;
	}

	private static BotSight.ItemInfo first( BotSight s, List<String> names ){
		for (BotSight.ItemInfo i : s.items) if (names.contains( i.name )) return i;
		return null;
	}

	private static double carried( BotSight s, String name ){
		int n = 0;
		for (BotSight.ItemInfo i : s.items) if (name.equals( i.name.equals( "?" ) ? i.kind : i.name )) n += i.n;
		return Math.min( n, 3 ) / 3.0;
	}

	//rings and artifacts: a slot for each kind and one for either
	private static boolean slotFree( BotSight s, BotSight.ItemInfo item ){
		if (!item.kind.equals( "ring" ) && !item.kind.equals( "artifact" )) return false;
		int same = 0, other = 0;
		for (BotSight.ItemInfo i : s.items){
			if (!i.worn) continue;
			if (i.name.equals( item.name )) return false;
			if (i.kind.equals( item.kind )) same++;
			else if (i.kind.equals( "ring" ) || i.kind.equals( "artifact" )) other++;
		}
		return same == 0 || same == 1 && other <= 1;
	}

	private static boolean wornCursed( BotSight s, String kind ){
		for (BotSight.ItemInfo i : s.items) if (i.kind.equals( kind ) && i.worn && i.cursed) return true;
		return false;
	}

	//of what the hero wears. The mage keeps the staff: no other weapon is better
	private static int wornTier( BotSight s, String kind ){
		for (BotSight.ItemInfo i : s.items) if (i.kind.equals( kind ) && i.worn) return i.name.equals( "MagesStaff" ) ? 9 : i.tier;
		return 0;
	}

	//with a person: whether the bot may take what lies there
	private boolean mine( BotSight s, int cell ){
		BotSight.HeapInfo h = s.things.get( cell );
		//(locked doors aren't in the list: the person opens them, and chests)
		if (h == null) return false;
		if (cell == called) return true;
		if (h.closed) return false;
		if (h.common) return true;
		if (theirs.contains( h.id )) return false;
		if (h.kind.equals( "missile" ) && thrown.contains( h.name )) return true;
		//the bosses drop one for each hero
		if (h.name.equals( "TengusMask" ) || h.name.equals( "KingsCrown" )){
			if (chosen.containsKey( h.name )) return chosen.get( h.name ) == h.id;
			chosen.put( h.name, h.id );
			return true;
		}
		//in need
		if (h.kind.equals( "food" ) && s.me.hunger >= 300 && s.me.food == 0) return true;
		if (h.name.equals( "Dewdrop" ) && s.me.hp < 0.4 * s.me.ht) return true;
		Boolean result = rolled.get( h.id );
		if (result == null){
			result = die.nextBoolean();
			rolled.put( h.id, result );
			if (!h.name.equals( "Dewdrop" )){
				rolledFor = h.title;
				won = result;
			}
		}
		return result;
	}

	//walking onto an item picks it up: true if the bot must not end its way there
	private boolean leaves( BotSight s, int cell ){
		return companion && s.things.containsKey( cell ) && !mine( s, cell );
	}

	private static void todo( List<String[]> list, String name, String move ){
		if (move != null) list.add( new String[]{ name, move } );
	}

	/** what needs no decision by the net: name and move, or null */
	String[] chore( BotSight s ){
		Map<String, String> moves = itemMoves( s, s.enemies );
		double health = s.me.hp / (double) Math.max( 1, s.me.ht );
		int apart = s.distance( s.me.pos, s.partner.pos );
		List<String[]> todo = new ArrayList<>();
		if (s.leave >= 0) todo( todo, "leave", "cell " + s.leave );
		//going berserk gives a shield, the bigger the fewer health is left, and has to be built up again for long
		if (s.me.rage && health < 0.5){
			for (BotSight.EnemyInfo e : s.enemies) if (e.seen && s.distance( s.me.pos, e.pos ) <= 2){
				todo( todo, "rage", "rage" );
				break;
			}
		}
		if (health < 0.35 && (!s.enemies.isEmpty() || health < 0.2)) todo( todo, "drink", moves.get( "drink" ) );
		if (companion && !s.enemies.isEmpty()){
			hunt( s, todo, moves );
			//they point somewhere else during a fight, or leave while the enemies are still far away
			boolean near = false;
			for (BotSight.EnemyInfo e : s.enemies) near |= s.distance( s.me.pos, e.pos ) <= 3;
			if (called >= 0 || !near && apart > LEASH) follow( s, todo, apart );
		}
		if (companion) for (BotSight.EnemyInfo e : s.enemies) if (e.fought && s.distance( s.me.pos, e.pos ) > 1) ashore( s, todo, e.pos );
		if (s.enemies.isEmpty()){
			if (companion && s.partner.downed){
				int[] way = way( s, s.partner.pos );
				if (way != null) todo( todo, "help", s.partner.wait > 0 && apart <= 1 ? "rest" : "cell " + way[GOAL] );
			}
			for (BotSight.ItemInfo i : s.items){
				if (i.name.equals( "TengusMask" ) || i.name.equals( "KingsCrown" )){
					todo( todo, "wear", "wear " + i.id );
				} else if (GOOD.contains( i.name ) && (i.kind.equals( "potion" ) || i.kind.equals( "scroll" )) && useful( s, i )){
					todo( todo, "upgrade", "item " + i.id + (i.kind.equals( "scroll" ) ? " READ" : " DRINK") );
				}
			}
			todo( todo, "equip", moves.get( "equip" ) );
			todo( todo, "eat", moves.get( "eat" ) );
			sellOrDrop( s, todo );
			food( s, todo, apart );
			//wands are worth more with the mage, whenever they meet (with a person the die has decided)
			int mage = HeroClass.MAGE.ordinal();
			if (!companion && s.me.cls != mage && s.partner.cls == mage && s.partner.room > 0 && !s.partner.downed && apart <= 1){
				for (BotSight.ItemInfo i : s.items) if (i.kind.equals( "wand" ) && !i.cursed){
					todo( todo, "give", "give " + i.id );
					break;
				}
			}
			//what something is should be known as early as possible, only fire and gas must not be the end of a hero.
			//Potions not beside a person
			if (health > 0.4 && s.me.hp >= 10 && (s.partner.downed || s.partner.hp >= 10 || apart > 4)){
				List<String[]> first = new ArrayList<>();
				if (unknown( s, moves.get( "read" ) )) todo( first, "read", moves.get( "read" ) );
				if (unknown( s, moves.get( "quaff" ) ) && (!companion || apart >= 3)) todo( first, "quaff", moves.get( "quaff" ) );
				todo.addAll( 0, first );
			}
			if (companion) follow( s, todo, apart );
		}
		for (String[] t : todo){
			if (!possible( s, t[1] )) continue;
			return t;
		}
		return null;
	}

	private static boolean unknown( BotSight s, String move ){
		for (BotSight.ItemInfo i : s.items) if (move != null && !i.known && move.startsWith( "item " + i.id + " " )) return true;
		return false;
	}

	//a full backpack takes neither better gear nor food from the partner: the worst spare gear goes
	//(or is sold, if there is a shop on this floor)
	private void sellOrDrop( BotSight s, List<String[]> todo ){
		BotSight.ItemInfo goods = null, worst = null;
		for (BotSight.ItemInfo i : s.items){
			if (!i.kind.equals( "armor" ) && !i.kind.equals( "weapon" ) || i.worn || i.name.equals( "MagesStaff" )) continue;
			if (i.tier > wornTier( s, i.kind ) && i.str <= s.me.str + 3) continue;
			if (goods == null && i.value > 0) goods = i;
			if (worst == null || i.tier < worst.tier) worst = i;
		}
		if (goods != null && s.keeper >= 0){
			if (s.distance( s.me.pos, s.keeper ) <= 1){
				todo( todo, "sell", "sell " + goods.id );
			} else if (count( tried, "sell" ) < 20){
				int[] way = way( s, s.keeper );
				if (way != null){
					add( tried, "sell" );
					todo( todo, "sell", "cell " + way[BEFORE] );
				}
			}
		}
		if (worst != null && s.me.room <= 1 && dropped.size() < 10) todo( todo, "drop", "item " + worst.id + " DROP" );
	}

	//each hero has a backpack of their own: a hungry partner without food gets some
	private void food( BotSight s, List<String[]> todo, int apart ){
		BotSight.ItemInfo food = item( s, "food" );
		boolean gives = food != null && s.partner.hunger >= 300 && s.partner.food == 0 && s.partner.room > 0
				&& (s.me.food > 1 || s.me.hunger < 300);
		//(a person decides for themselves when to give some)
		boolean fetches = !companion && s.me.hunger >= 300 && s.me.food == 0 && s.partner.food > 0;
		if (!gives && !fetches || s.partner.downed) return;
		if (apart <= 1){
			if (gives) todo( todo, "give", "give " + food.id );
		} else if (count( tried, "give" ) < 40){
			int[] way = way( s, s.partner.pos );
			if (way != null){
				add( tried, "give" );
				todo( todo, "give", "cell " + way[BEFORE] );
			}
		}
	}

	//to the edge of the water, next to the piranha the person fights (way() doesn't lead into its pool)
	private void ashore( BotSight s, List<String[]> todo, int piranha ){
		int[] best = null;
		for (int dy = -s.width; dy <= s.width; dy += s.width) for (int dx = -1; dx <= 1; dx++){
			int cell = piranha + dy + dx;
			if (cell == piranha || cell == s.partner.pos) continue;
			int[] way = way( s, cell );
			if (way != null && way[GOAL] == cell && (best == null || way[STEPS] < best[STEPS])) best = way;
		}
		if (best != null) todo( todo, "help", "cell " + best[GOAL] );
	}

	//the enemy the person points at comes first
	private void hunt( BotSight s, List<String[]> todo, Map<String, String> moves ){
		if (prey == -1) return;
		BotSight.EnemyInfo e = null;
		for (BotSight.EnemyInfo x : s.enemies) if (x.id == prey) e = x;
		//dead or out of sight
		if (e == null){
			prey = -1;
			return;
		}
		if (e.immune) return;
		String shot = moves.get( "shoot" );
		if (shot != null && e.seen && e.line) todo( todo, "prey", shot.substring( 0, shot.lastIndexOf( ' ' ) + 1 ) + e.pos );
		int[] way = search( s, Collections.singletonMap( "attack", Collections.singletonList( e.pos ) ) ).get( "attack" );
		if (way != null && way[BEFORE] != s.partner.pos) todo( todo, "prey", "cell " + (e.seen ? way[GOAL] : way[BEFORE]) );
	}

	//the person leads: the bot comes where they point, to the stairs when they wait there, and not too far away
	private void follow( BotSight s, List<String[]> todo, int apart ){
		if (called >= 0){
			int[] way = way( s, called );
			//something they point at is fetched, or opened
			boolean thing = s.things.containsKey( called ) && s.me.pos != called;
			if (way == null || way[STEPS] <= 1 && (!thing || add( tried, "called" ) > 6)){
				called = -1;
				tried.remove( "called" );
				stay = s.turns + 10;
			}
			else todo( todo, "called", "cell " + (called == s.partner.pos || called == s.exit ? way[BEFORE] : way[GOAL]) );
		}
		if (s.partner.downed) return;
		boolean leaving = s.exit >= 0 && s.distance( s.partner.pos, s.exit ) <= 1 && apart > s.stairs;
		if (!leaving && s.turns < stay){
			todo( todo, "wait", "rest" );
			return;
		}
		if (!leaving && apart <= 2){
			following = false;
			return;
		}
		int[] way = way( s, s.partner.pos );
		following = way != null && (leaving || way[STEPS] >= (following ? CLOSE + 1 : FOLLOW));
		if (following) todo( todo, "follow", "cell " + way[BEFORE] );
	}

	private static int rank( BotSight.EnemyInfo e ){
		return e.hp + (e.type.equals( "NecroSkeleton" ) ? 100000 : 0);
	}

	//the first cell of the way: the game doesn't know which cells the bot walks around
	private static String firstStep( BotSight s, String move, int blocked ){
		if (!move.startsWith( "cell " ) || target( move ) == s.me.pos) return move;
		int step = step( s.map, s.width, s.me.pos, target( move ), blocked );
		return step < 0 ? null : "cell " + step;
	}

	//the first cell on the way, the goal itself if there is none. With a cell that is blocked: -1 if there is none
	private static int step( char[] map, int w, int start, int goal, int blocked ){
		if (goal == start) return goal;
		int[] before = new int[map.length];
		Arrays.fill( before, -1 );
		if (blocked >= 0) before[blocked] = blocked;
		before[start] = start;
		ArrayDeque<Integer> queue = new ArrayDeque<>();
		queue.add( start );
		while (!queue.isEmpty()){
			int cell = queue.poll();
			if (cell == goal && goal != blocked){
				while (before[cell] != start) cell = before[cell];
				return cell;
			}
			if (map[cell] != '.' && cell != start) continue;
			for (int d : new int[]{ -w, -1, 1, w, -w - 1, -w + 1, w - 1, w + 1 }){
				int n = cell + d;
				if (n < 0 || n >= before.length || before[n] != -1 || map[n] != '.' && n != goal) continue;
				before[n] = cell;
				queue.add( n );
			}
		}
		return blocked >= 0 ? -1 : goal;
	}


	//the next move on a way which is barred by a known trap: something thrown on it from afar sets it off. Without
	//anything to throw the bot has to walk over it. s.map has the traps open at this moment, closed has them not
	private String pastTrap( BotSight s, char[] closed, int goal ){
		int pos = s.me.pos, w = s.width, trap = pos;
		Set<Integer> seen = new HashSet<>();
		while (trap != goal && !seen.contains( trap ) && (trap == pos || closed[trap] == '.')){
			seen.add( trap );
			trap = step( s.map, w, trap, goal, -1 );
		}
		BotSight.ItemInfo missile = null;
		for (BotSight.ItemInfo i : s.items) if (missile == null && i.kind.equals( "missile" ) && i.n > 0) missile = i;
		if (missile != null && closed[trap] != '.' && s.ground[trap] == 't') for (int least = 3; least >= 2; least--){
			int place = -1;
			for (int d : new int[]{ -w, -1, 1, w, -w - 1, -w + 1, w - 1, w + 1 }){
				for (int k = 1; k <= 6; k++){
					int c = trap + d * k;
					if (c < 0 || c >= closed.length || closed[c] != '.' && c != pos) break;
					if (k < least || c != pos && step( closed, w, pos, c, trap ) < 0) continue;
					if (place == -1 || s.distance( pos, c ) < s.distance( pos, place )
							|| s.distance( pos, c ) == s.distance( pos, place ) && c < place) place = c;
				}
			}
			if (place == -1) continue;
			String move = place == pos ? "aim " + missile.id + " THROW " + trap : "cell " + place;
			if (count( tried, pos + " " + move ) <= 2) return move;
		}
		return "cell " + step( s.map, w, pos, goal, -1 );
	}

	//whether the partner stands right beside the bot in a corridor or a door: the game finds no way past them
	private static boolean inTheWay( BotSight s ){
		int cell = s.partner.pos, w = s.width, open = 0;
		if (s.partner.downed || s.distance( s.me.pos, cell ) > 1) return false;
		for (int d : new int[]{ -w, -1, 1, w }) if (walkable( s, cell + d )) open++;
		return open <= 2;
	}

	//how many cells the one who follows keeps to the leader at most
	private static final int TOGETHER = 5;
	//running away from them only gives them free hits
	private static final List<String> FAST = Arrays.asList( "Bat", "Bee", "Crab", "Piranha", "PhantomPiranha" );

	//of two bots the warrior goes ahead, the other one follows
	private static boolean leads( BotSight s ){
		boolean me = s.me.cls == HeroClass.WARRIOR.ordinal(), partner = s.partner.cls == HeroClass.WARRIOR.ordinal();
		return me == partner ? s.index == 0 : me;
	}

	/** the numbers which describe the situation, and the possible options with the game's move for each */
	Choice options( BotSight s ){
		final BotSight.HeroInfo me = s.me, partner = s.partner;
		final int pos = me.pos, w = s.width;
		List<BotSight.EnemyInfo> enemies = new ArrayList<>( s.enemies );
		Collections.sort( enemies, (a, b) -> s.distance( pos, a.pos ) - s.distance( pos, b.pos ) );
		int apart = s.distance( pos, partner.pos );
		Map<String, String> moves = itemMoves( s, enemies );
		if (companion && apart < 3) moves.remove( "quaff" );

		//the gold belongs to both: a person decides what it is spent on
		Set<Integer> shop = new HashSet<>();
		if (enemies.isEmpty() && !companion) for (BotSight.ShopInfo i : s.shop){
			if (i.price <= s.purse && i.pos != partner.pos && (WANTED.contains( i.name )
					|| i.kind.equals( "armor" ) && i.tier > wornTier( s, "armor" ))) shop.add( i.pos );
		}
		Map<String, List<Integer>> goals = new LinkedHashMap<>();
		List<Integer> loot = new ArrayList<>(), attack = new ArrayList<>();
		for (int c : s.heaps) if (c != partner.pos && !dropped.contains( c ) && (!companion || mine( s, c ))) loot.add( c );
		if (loot.size() > 1 && !companion && !partner.downed){
			//not both to the same one
			int theirs = -1;
			for (int c : loot){
				int d = theirs == -1 ? 1 : s.distance( partner.pos, theirs ) - s.distance( partner.pos, c );
				if (d > 0 || d == 0 && c < theirs) theirs = c;
			}
			if (s.distance( partner.pos, theirs ) < s.distance( pos, theirs )) loot.remove( Integer.valueOf( theirs ) );
		}
		loot.addAll( shop );
		BotSight.EnemyInfo beside = null;
		for (BotSight.EnemyInfo e : enemies) {
			//not into the water to a piranha, but from the edge if the person fights one
			if (!e.immune && (!e.type.equals( "Piranha" ) || e.fought || s.distance( s.me.pos, e.pos ) <= 1)) attack.add( e.pos );
			//next to the bot the one who heals the others (a necromancer its skeleton), or else the weakest
			if (!e.immune && s.distance( s.me.pos, e.pos ) <= 1 && (beside == null || rank( e ) < rank( beside )
					|| rank( e ) == rank( beside ) && e.pos < beside.pos)) beside = e;
		}
		//the person leads: no fights far away from them, but whoever comes close to the bot is fought
		if (companion && !partner.downed) for (BotSight.EnemyInfo e : enemies){
			if (s.distance( partner.pos, e.pos ) > LEASH + 2 && s.distance( pos, e.pos ) > 2) attack.remove( Integer.valueOf( e.pos ) );
		}
		if (beside != null){
			attack.clear();
			attack.add( beside.pos );
		}
		goals.put( "loot", loot );
		goals.put( "attack", attack );
		goals.put( "partner", Collections.singletonList( partner.pos ) );
		//the stairs only work with the partner close by and standing: until then there is nothing to do on the
		//last step. If the partner stands on them, they are the one to go down.
		boolean together = apart <= s.stairs && !partner.downed;
		if (s.exit >= 0 && s.exit != partner.pos && (together || s.distance( pos, s.exit ) > 1)){
			goals.put( "exit", Collections.singletonList( s.exit ) );
		}
		Map<String, int[]> found = search( s, goals );
		if (!givenUp.isEmpty() && s.turns >= cleared + 30 && !found.containsKey( "loot" ) && !found.containsKey( "attack" )
				&& !found.containsKey( "exit" ) && !found.containsKey( "explore" )){
			//nothing left to do: maybe something has changed where nothing was found before
			givenUp.clear();
			tried.clear();
			cleared = s.turns;
			found = search( s, goals );
		}
		if (companion){
			for (String name : new String[]{ "loot", "explore" }){
				//(near as the crow flies can be a long way round)
				if (found.containsKey( name ) && (s.distance( found.get( name )[GOAL], partner.pos ) > LEASH
						|| found.get( name )[STEPS] >= FOLLOW)) found.remove( name );
			}
		}
		idle = !found.containsKey( "loot" ) && !found.containsKey( "explore" ) && enemies.isEmpty();

		Map<String, String> overTrap = new HashMap<>();
		List<String> barred = partner.downed ? Collections.singletonList( "partner" ) : Arrays.asList( "loot", "exit", "explore", "attack" );
		boolean foe = false;
		for (BotSight.EnemyInfo e : enemies) foe |= e.seen && s.distance( pos, e.pos ) <= 1;
		if ((!companion || partner.downed) && !foe && Collections.disjoint( found.keySet(), barred ) && pos != s.exit
				&& (me.hp >= 0.7 * me.ht || me.hunger >= 300)){
			//a known trap bars the only way on: over it, step by step
			List<Integer> traps = new ArrayList<>();
			for (int i = 0; i < s.map.length; i++) if (s.ground[i] == 't' && s.map[i] != '.') traps.add( i );
			char[] closed = s.map.clone();
			for (int i : traps) s.map[i] = '.';
			if (!traps.isEmpty()) for (Map.Entry<String, int[]> way : search( s, goals ).entrySet()){
				String name = way.getKey();
				if (!barred.contains( name )) continue;
				String step = pastTrap( s, closed, way.getValue()[GOAL] );
				if (step.equals( "cell " + partner.pos )) continue;
				found.put( name, way.getValue() );
				overTrap.put( name, step );
			}
			for (int i : traps) s.map[i] = closed[i];
		}
		//going down early means meeting the next boss too weak: first the floor is explored and the heroes recover,
		//unless they are starving or have been here for long
		int hunger = Math.max( me.hunger, partner.hunger ), meals = me.food + partner.food;
		//(every turn makes hungry: no long search or rest when the way down is known)
		boolean wayDown = found.containsKey( "exit" ) || s.exit >= 0 && s.distance( pos, s.exit ) <= 1;
		//(the partner may stand on the stairs already)
		wayDown |= s.exit == partner.pos && found.containsKey( "partner" );
		int withheld = -1;
		if (found.containsKey( "exit" ) && hunger < (meals > 0 ? 300 : 200) && s.turns < arrived + patience( s )){
			double well = healthy( s );
			boolean hurt = me.hp < well * me.ht || partner.hp < well * partner.ht;
			if (found.containsKey( "loot" ) || found.containsKey( "explore" ) || hurt && enemies.isEmpty()){
				if (!hurt) withheld = found.get( "exit" )[GOAL];
				found.remove( "exit" );
				goals.remove( "exit" );
			}
		} else if (!companion && found.containsKey( "exit" ) && enemies.isEmpty() && !partner.downed){
			//only what lies nearby is still picked up
			found.remove( "explore" );
			if (found.containsKey( "loot" ) && found.get( "loot" )[STEPS] > 8) found.remove( "loot" );
		}
		if (found.containsKey( "attack" ) && !overTrap.containsKey( "attack" ) && found.get( "attack" )[BEFORE] == partner.pos){
			//the partner fights there already: another way, or none. Else the two change places again and again
			char there = s.map[partner.pos];
			s.map[partner.pos] = '#';
			int[] other = search( s, Collections.singletonMap( "attack", attack ) ).get( "attack" );
			s.map[partner.pos] = there;
			if (other == null || other[STEPS] > found.get( "attack" )[STEPS] + 6) found.remove( "attack" );
			else found.put( "attack", other );
		}
		for (String name : new String[]{ "attack", "loot", "exit", "explore" }){
			if (found.containsKey( name )) moves.put( name, "cell " + found.get( name )[GOAL] );
		}
		for (String name : overTrap.keySet()) if (found.containsKey( name )) moves.put( name, overTrap.get( name ) );
		if (found.containsKey( "loot" ) && shop.contains( found.get( "loot" )[GOAL] ) && !overTrap.containsKey( "loot" )) moves.put( "loot", "buy " + found.get( "loot" )[GOAL] );
		if (shop.contains( pos ) && !givenUp.contains( pos )) moves.put( "loot", "buy " + pos );
		if (found.containsKey( "attack" ) && !overTrap.containsKey( "attack" )){
			int goal = found.get( "attack" )[GOAL], before = found.get( "attack" )[BEFORE];
			for (BotSight.EnemyInfo e : enemies){
				if (e.pos != goal || e.seen) continue;
				if (before == pos) moves.remove( "attack" );
				else moves.put( "attack", "cell " + before );
			}
		}
		if (goals.containsKey( "exit" ) && s.exit == pos) moves.put( "exit", "cell " + pos );
		if (companion && moves.containsKey( "exit" )){
			//only up to the stairs: the person decides when to go down
			if (found.containsKey( "exit" ) && found.get( "exit" )[STEPS] > 1
					&& s.distance( s.exit, partner.pos ) <= LEASH) moves.put( "exit", "cell " + found.get( "exit" )[BEFORE] );
			else moves.remove( "exit" );
		}
		if (!partner.downed && apart <= 1) found.remove( "partner" );
		if (found.containsKey( "partner" ) && !overTrap.containsKey( "partner" )){
			//walking onto a standing partner would swap the places
			moves.put( "partner", "cell " + found.get( "partner" )[partner.downed ? GOAL : BEFORE] );
			//was revived only a short time ago
			if (partner.downed && partner.wait > 0 && apart <= 1) moves.put( "partner", "rest" );
		}
		if (!enemies.isEmpty()){
			int best = -1, bestDist = -1;
			for (int d : new int[]{ -w - 1, -w, -w + 1, -1, 1, w - 1, w, w + 1 }){
				int c = pos + d;
				if (!walkable( s, c ) || c == partner.pos || leaves( s, c )) continue;
				int near = Integer.MAX_VALUE;
				for (BotSight.EnemyInfo e : enemies) near = Math.min( near, s.distance( c, e.pos ) );
				if (near > 0 && near > bestDist){
					best = c;
					bestDist = near;
				}
			}
			if (best != -1) moves.put( "retreat", "cell " + best );
			moves.put( "rest", "rest" );
		} else {
			//healthy heroes only wait for their partner
			//(nobody recovers on a locked boss floor: sleeping until healed would never end there)
			if (me.hp < healthy( s ) * me.ht && me.hunger < 450 && !s.locked) moves.put( "rest", "sleep" );
			else if (partner.hp < healthy( s ) * partner.ht && partner.hunger < 450 && !s.locked || apart > s.stairs) moves.put( "rest", "rest" );
			int place = wayDown ? -1 : searchPlace( s );
			if (place == -1 && !wayDown){
				//everywhere already: once more, and closer together
				searched.clear();
				gap = 2;
				place = searchPlace( s );
			}
			if (place != -1) moves.put( "search", place == pos ? "search" : "cell " + place );
		}
		int end = !enemies.isEmpty() || s.locked || foodIsShort( s ) ? -1 : deadEnd( s );
		s.deadEnd = end != -1;
		if (s.deadEnd) moves.put( "search", end == pos ? "search" : "cell " + end );
		if (inTheWay( s )) for (String name : new String[]{ "loot", "exit", "explore", "search" }){
			if (!moves.containsKey( name ) || firstStep( s, moves.get( name ), partner.pos ) != null) continue;
			//the heroes change places, but not back at once: one of them waits longer. A person isn't pushed around
			if (!companion && s.turns >= swapped + (s.index > 0 ? 10 : 30)) moves.put( name, "cell " + partner.pos );
			else moves.remove( name );
		}
		if (s.closed) for (String name : new String[]{ "attack", "exit", "partner" }){
			if (!moves.containsKey( name )) continue;
			String step = firstStep( s, moves.get( name ), -1 );
			//the partner goes first
			if (!partner.downed && step.equals( "cell " + partner.pos )) moves.remove( name );
			else moves.put( name, step );
		}
		if (!companion && !leads( s ) && !partner.downed && found.containsKey( "partner" ) && enemies.isEmpty()){
			//the leader chooses the way, only what lies close to them is picked up on it
			if (found.containsKey( "loot" ) && s.distance( found.get( "loot" )[GOAL], partner.pos ) > TOGETHER) moves.remove( "loot" );
			moves.remove( "explore" );
			moves.remove( "search" );
			if (s.exit >= 0 && s.distance( partner.pos, s.exit ) > TOGETHER) moves.remove( "exit" );
			if (!moves.containsKey( "rest" )) moves.put( "rest", "rest" );
		}
		for (String name : moves.keySet().toArray( new String[0] )){
			if (!possible( s, moves.get( name ) )) moves.remove( name );
		}
		//what is left here can't be reached
		if (!companion && withheld != -1 && enemies.isEmpty() && Collections.disjoint( moves.keySet(), Arrays.asList( "loot", "explore", "search", "exit" ) )
				&& possible( s, "cell " + withheld )) moves.put( "exit", "cell " + withheld );
		//hungry without food: new food is only found by going on, not by waiting or looking for hidden doors
		if (hunger >= 300 && meals == 0 && enemies.isEmpty() && !partner.downed
				&& (moves.containsKey( "loot" ) || moves.containsKey( "explore" ) || moves.containsKey( "exit" ))){
			moves.remove( "rest" );
			moves.remove( "search" );
		}
		if (companion){
			//a long sleep would leave the person alone, and hidden doors are theirs to look for, except in dead ends
			if (moves.containsKey( "rest" )) moves.put( "rest", "rest" );
			if (!s.deadEnd) moves.remove( "search" );
			//done here: stay close and wait for them
			if (idle && !moves.containsKey( "exit" )){
				if (apart <= 3) moves.remove( "partner" );
				if (apart <= 3 || !moves.containsKey( "partner" )) moves.put( "rest", "rest" );
			}
		}
		if (moves.isEmpty()) moves.put( "rest", "rest" );

		Choice choice = new Choice();
		choice.moves = moves;
		choice.features = features( s, enemies, found, moves, apart );
		return choice;
	}

	private int at;

	private void put( float[] f, double value ){
		f[at++] = (float) value;
	}

	private float[] features( BotSight s, List<BotSight.EnemyInfo> enemies, Map<String, int[]> found, Map<String, String> moves, int apart ){
		BotSight.HeroInfo me = s.me, partner = s.partner;
		BotSight.EnemyInfo e = enemies.isEmpty() ? null : enemies.get( 0 );
		int beside = 0, health = 0, dew = 0, food = 0, searches = 0;
		for (BotSight.EnemyInfo x : enemies){
			if (s.distance( me.pos, x.pos ) <= 1) beside++;
			health += x.hp;
		}
		for (BotSight.ItemInfo i : s.items){
			if (i.kind.equals( "waterskin" )) dew += i.n;
			if (i.kind.equals( "food" )) food += i.n;
		}
		for (int n : searched.values()) searches += n;
		float[] f = new float[FEATURES];
		at = 0;
		put( f, s.index );
		put( f, me.hp / (double) Math.max( 1, me.ht ) );
		put( f, me.ht / 100.0 );
		put( f, me.lvl / 10.0 );
		put( f, me.hunger / 450.0 );
		put( f, me.shield / 20.0 );
		put( f, partner.hp / (double) Math.max( 1, partner.ht ) );
		put( f, partner.downed ? 1 : 0 );
		put( f, Math.min( apart, 20 ) / 20.0 );
		put( f, s.depth / 10.0 );
		put( f, enemies.size() / 5.0 );
		put( f, e == null ? 1 : Math.min( s.distance( me.pos, e.pos ), 10 ) / 10.0 );
		put( f, e == null ? 0 : e.hp / (double) Math.max( 1, e.ht ) );
		put( f, e == null ? 0 : e.ht / 100.0 );
		put( f, beside / 4.0 );
		put( f, health / 100.0 );
		put( f, named( s, "PotionOfHealing" ) != null ? 1 : 0 );
		put( f, dew / 20.0 );
		put( f, food / 5.0 );
		//the last one worn counts, as in the training (e.g. a second weapon)
		int armor = 0, weapon = 0;
		for (BotSight.ItemInfo i : s.items){
			if (i.worn && i.kind.equals( "armor" )) armor = i.tier;
			if (i.worn && i.kind.equals( "weapon" )) weapon = i.tier;
		}
		put( f, armor / 5.0 );
		put( f, weapon / 5.0 );
		put( f, (me.str - 10) / 10.0 );
		put( f, s.exit >= 0 ? 1 : 0 );
		put( f, Math.min( searches, 20 ) / 20.0 );
		put( f, s.locked ? 1 : 0 );
		put( f, s.depth % 5 / 5.0 );
		put( f, s.strength / 100.0 );
		put( f, Math.min( s.purse, 1000 ) / 1000.0 );
		put( f, me.hp / 100.0 );
		put( f, partner.hp / 100.0 );
		for (int i = 0; i < ENEMIES; i++){
			BotSight.EnemyInfo x = i < enemies.size() ? enemies.get( i ) : null;
			put( f, x == null ? 0 : 1 );
			put( f, x == null ? 0 : Math.min( s.distance( me.pos, x.pos ), 10 ) / 10.0 );
			put( f, x == null ? 0 : x.hp / 100.0 );
			put( f, x != null && x.seen && !x.immune ? 1 : 0 );
			put( f, x != null && x.line ? 1 : 0 );
		}
		for (String name : new String[]{ "loot", "exit", "explore", "partner" }){
			int[] way = found.get( name );
			put( f, way == null ? 0 : 1 );
			put( f, way == null ? 1 : Math.min( way[STEPS], 40 ) / 40.0 );
		}
		for (int i = 0; i < OLD_OPTIONS; i++) put( f, moves.containsKey( OPTIONS[i] ) ? 1 : 0 );
		for (BotSight.HeroInfo h : new BotSight.HeroInfo[]{ me, partner }){
			for (int c = 0; c < CLASSES; c++) put( f, h.cls == c ? 1 : 0 );
		}
		for (int i = OLD_OPTIONS; i < OPTIONS.length; i++) put( f, moves.containsKey( OPTIONS[i] ) ? 1 : 0 );
		//who the nearest enemy is, and everyone in sight (the last place is for all others)
		double[] nearest = new double[TYPES.size() + 1], crowd = new double[TYPES.size() + 1];
		for (BotSight.EnemyInfo x : enemies){
			int n = TYPES.indexOf( x.type );
			if (n < 0) n = TYPES.size();
			crowd[n] += 1 / 3.0;
			if (x == e) nearest[n] = 1;
		}
		for (double v : nearest) put( f, v );
		for (double v : crowd) put( f, v );
		for (String name : POTIONS) put( f, carried( s, "PotionOf" + name ) );
		for (String name : SCROLLS) put( f, carried( s, "ScrollOf" + name ) );
		put( f, carried( s, "potion" ) );
		put( f, carried( s, "scroll" ) );

		put( f, me.rage ? 1 : 0 );
		put( f, partner.rage ? 1 : 0 );
		for (String kind : new String[]{ "armor", "weapon" }){
			BotSight.ItemInfo worn = null;
			for (BotSight.ItemInfo i : s.items) if (i.worn && i.kind.equals( kind )) worn = i;
			put( f, worn == null ? 0 : Math.min( Math.max( worn.level, -3 ), 15 ) / 10.0 );
			put( f, worn != null && worn.known ? 1 : 0 );
		}
		for (String n : STATES) put( f, me.states.contains( n ) ? 1 : 0 );
		for (String n : STATES) put( f, partner.states.contains( n ) ? 1 : 0 );
		for (String n : STATES) put( f, e != null && e.states.contains( n ) ? 1 : 0 );
		for (int i = 0; i < ENEMIES; i++){
			put( f, i < enemies.size() && enemies.get( i ).asleep ? 1 : 0 );
			put( f, i < enemies.size() && enemies.get( i ).champion ? 1 : 0 );
		}
		int past = choices.size();
		for (int back = 1; back <= 2; back++){
			for (String n : OPTIONS) put( f, past >= back && choices.get( past - back ).equals( n ) ? 1 : 0 );
		}
		double[] now = health( s ), last = past > 0 ? healths.get( past - 1 ) : now, first = past > 0 ? healths.get( 0 ) : now;
		for (int i = 0; i < 3; i++) put( f, Math.min( Math.max( now[i] - last[i], -1 ), 1 ) );
		for (int i = 0; i < 2; i++) put( f, Math.min( Math.max( now[i] - first[i], -1 ), 1 ) );
		put( f, Math.min( s.turns - arrived, 1500 ) / 1500 );
		return f;
	}

	//the net was trained to choose by chance, the better the more often: always taking the best one gets stuck
	private static String best( float[] ratings, Map<String, String> moves ){
		float max = Float.NEGATIVE_INFINITY;
		for (int i = 0; i < OPTIONS.length; i++) if (moves.containsKey( OPTIONS[i] )) max = Math.max( max, ratings[i] );
		double sum = 0;
		double[] chance = new double[OPTIONS.length];
		for (int i = 0; i < OPTIONS.length; i++){
			if (moves.containsKey( OPTIONS[i] )) sum += chance[i] = Math.exp( ratings[i] - max );
		}
		//not the game's own random numbers, they belong to the dungeon
		double r = Math.random() * sum;
		String last = null;
		for (int i = 0; i < OPTIONS.length; i++){
			if (chance[i] == 0) continue;
			last = OPTIONS[i];
			r -= chance[i];
			if (r <= 0) break;
		}
		return last;
	}

	/** fixed rules instead of the net */
	String rule( BotSight s, Map<String, String> can ){
		double health = s.me.hp / (double) Math.max( 1, s.me.ht );
		List<String> order = new ArrayList<>( Arrays.asList( "shoot", "attack", "equip", "eat", "loot", "read", "quaff",
				"explore", "exit", "partner", "search", "rest" ) );
		if (health < 0.4) order.add( 0, "drink" );
		if (s.enemies.isEmpty()){
			//(else nobody recovers)
			if (health < (foodIsShort( s ) ? 0.4 : 0.6) && s.me.hunger < 450 && !s.locked) order.add( 0, "rest" );
			if (!s.partner.downed && s.distance( s.me.pos, s.partner.pos ) <= 8 && s.exit != s.partner.pos){
				//looking for hidden doors goes faster in two places
				order.remove( "partner" );
				order.add( order.indexOf( "search" ) + 1, "partner" );
			}
			if (s.partner.downed) order.add( 0, "partner" );
		} else {
			//two fight better than one
			if (s.partner.downed && s.partner.wait <= 0 && s.distance( s.me.pos, s.partner.pos ) <= 6) order.add( 0, "partner" );
			boolean immune = false, open = false;
			for (BotSight.EnemyInfo e : s.enemies) if (e.seen){
				immune |= e.immune;
				open |= !e.immune;
			} else open |= e.type.equals( "Pylon" ) && !e.immune;
			//e.g. the fists of the last boss: they can only be hurt away from it
			if (immune && !open) order.add( order.indexOf( "explore" ), "retreat" );
		}
		if (s.deadEnd){
			order.remove( "search" );
			order.add( order.indexOf( "explore" ), "search" );
		}
		//everything is explored, but the partner isn't at the stairs yet: wait instead of searching for doors
		if (s.exit >= 0 && s.distance( s.me.pos, s.exit ) <= 1){
			order.remove( "search" );
			if (!s.partner.downed) order.remove( "partner" );
		}
		//starving: down to the next food together, whatever is left here
		boolean foe = false;
		for (BotSight.EnemyInfo e : s.enemies) foe |= e.seen;
		if (Math.max( s.me.hunger, s.partner.hunger ) >= 300 && s.me.food + s.partner.food == 0 && !s.partner.downed && s.exit >= 0 && !foe){
			order.add( 0, "exit" );
			if (s.distance( s.me.pos, s.exit ) <= 1 && s.distance( s.me.pos, s.partner.pos ) > s.stairs) order.add( 0, "rest" );
		}
		int apart = s.distance( s.me.pos, s.partner.pos );
		if (!s.partner.downed && can.containsKey( "partner" ) && apart > 2){
			String before = null;
			if (foe){
				//nobody fights alone: first to the other one. Who is caught alone runs there: enemies as fast as a hero
				//only follow and don't get to hit. It isn't worth it if they are faster or nearly beaten
				boolean beside = false, fast = false;
				int strength = 0;
				for (BotSight.EnemyInfo e : s.enemies){
					if (!e.seen || e.asleep) continue;
					beside |= s.distance( s.me.pos, e.pos ) <= 1;
					fast |= FAST.contains( e.type );
					strength += e.hp;
				}
				//(once running, right up to the other one)
				if (!beside) before = apart > TOGETHER ? "attack" : null;
				else if (strength > 0.4 * s.me.hp && !fast) before = order.get( 0 );
			} else if (!companion && apart > (leads( s ) ? 2 * TOGETHER : TOGETHER)){
				//(how far from a person: see follow())
				before = order.get( order.get( 0 ).equals( "rest" ) || order.get( 0 ).equals( "drink" ) ? 1 : 0 );
			}
			if (before != null && !before.equals( "partner" )){
				order.remove( "partner" );
				order.add( order.indexOf( before ), "partner" );
			}
		}
		for (String name : order) if (can.containsKey( name )) return name;
		return can.keySet().iterator().next();
	}
}
