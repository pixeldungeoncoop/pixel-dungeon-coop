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

package com.shatteredpixel.shatteredpixeldungeon.coop;

import com.watabou.noosa.Game;
import com.shatteredpixel.shatteredpixeldungeon.items.Heap;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.Net;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.levels.traps.Trap;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.TreeMap;

/**
 * Records what is needed to judge the balance afterwards, on the device where the game logic runs: the
 * values of the game, every damage, attacks, kills, floors, and a summary per floor. It is part of the shared
 * debug log. Lines start with a kind and consist of key=value pairs, see docs/balancing.md.
 * Also writes the line of the game log for each damage.
 */
public class BalanceLog {

	private static final String FILE = "balance_log.txt";
	private static final int MAX_LINES = 30000;

	private static final ArrayDeque<String> lines = new ArrayDeque<>();
	private static String previous = null;
	private static boolean previousRead = false;

	private static final SimpleDateFormat TIME = new SimpleDateFormat( "HH:mm:ss", Locale.ROOT );

	//the current floor
	private static class HeroStats {
		int dealt, taken, shielded, healed, attacks, hits, dodged, kills, downs, revives;
		int lowestHp = 100;
	}

	private static final HashMap<Integer, HeroStats> stats = new HashMap<>();
	private static final TreeMap<String, Integer> damageBySource = new TreeMap<>();
	private static float floorStart = 0;
	private static long floorStartReal = 0;
	private static int floorDepth = -1, floorBranch = 0;

	private static boolean active(){
		return !Net.isClient();
	}

	//the game moves its clock back now and then, the time played so far is added to the statistics then
	private static float gameTime(){
		return Statistics.duration + Actor.now();
	}

	private static synchronized void add( String kind, String text ){
		lines.addLast( TIME.format( new Date() ) + " t=" + String.format( Locale.ROOT, "%.1f", gameTime() )
				+ " d=" + Dungeon.depth + (Dungeon.branch != 0 ? " b=" + Dungeon.branch : "") + " " + kind + " " + text );
		while (lines.size() > MAX_LINES) lines.removeFirst();
	}

	private static String id( Char ch ){
		if (ch instanceof Hero && Party.heroes.contains( ch )) return "h" + Party.indexOf( (Hero) ch );
		return ch == null ? "-" : ch.getClass().getSimpleName();
	}

	private static String sourceId( Object src ){
		if (src instanceof Char) return id( (Char) src );
		if (src instanceof Class) return ((Class<?>) src).getSimpleName();
		return src == null ? "-" : src.getClass().getSimpleName();
	}

	private static HeroStats statsOf( Hero h ){
		int index = Party.indexOf( h );
		HeroStats s = stats.get( index );
		if (s == null){
			s = new HeroStats();
			stats.put( index, s );
		}
		return s;
	}

	//the values of the game, when it starts or is loaded
	public static synchronized void config( String reason ){
		if (!active()) return;
		StringBuilder sb = new StringBuilder( "reason=" + reason );
		BalanceParam.Difficulty d = BalanceParam.currentPreset();
		sb.append( " difficulty=" ).append( d == null ? "own" : d.name().toLowerCase( Locale.ENGLISH ) );
		sb.append( " saving=" ).append( BalanceParam.savingAllowed() );
		sb.append( " seed=" ).append( Dungeon.seed );
		sb.append( " version=" ).append( Game.version );
		for (BalanceParam p : BalanceParam.values()){
			sb.append( ' ' ).append( p.key() ).append( '=' ).append( p.get() );
		}
		add( "config", sb.toString() );
		//nothing of the game before belongs to this one
		floorDepth = -1;
		stats.clear();
		damageBySource.clear();
		knownHealth.clear();
	}

	//a floor was entered: the summary of the one before, and how the heroes arrive
	public static synchronized void floor(){
		if (!active() || Dungeon.level == null) return;
		summary( "floor_end" );
		knownHealth.clear();
		floorStart = gameTime();
		floorStartReal = System.currentTimeMillis();
		floorDepth = Dungeon.depth;
		floorBranch = Dungeon.branch;
		StringBuilder sb = new StringBuilder( "level=" + Dungeon.level.getClass().getSimpleName() );
		sb.append( " mobs=" ).append( Dungeon.level.mobs.size() ).append( " gold=" ).append( Dungeon.gold );
		sb.append( " upgrades_used=" ).append( Statistics.upgradesUsed );
		for (Hero h : Party.heroes){
			sb.append( ' ' ).append( id( h ) ).append( "=" ).append( h.heroClass.name() )
					.append( ",lvl" ).append( h.lvl ).append( ",hp" ).append( h.HP ).append( '/' ).append( h.HT )
					.append( ",str" ).append( h.STR() )
					.append( ",weapon:" ).append( itemId( h.belongings.weapon() ) )
					.append( ",armor:" ).append( itemId( h.belongings.armor() ) );
		}
		add( "floor_start", sb.toString() );
		floorContent();
		inventory();
	}

	//what waits on this floor: enemies with their health, and the items lying around
	private static void floorContent(){
		TreeMap<String, Integer> mobs = new TreeMap<>();
		for (Mob m : Dungeon.level.mobs){
			count( mobs, id( m ) + "/" + m.HT + "hp", 1 );
		}
		TreeMap<String, Integer> loot = new TreeMap<>();
		for (Heap heap : Dungeon.level.heaps.valueList()){
			for (Item item : heap.items){
				count( loot, (heap.type == Heap.Type.FOR_SALE ? "shop:" : "") + itemId( item ), item.quantity() );
			}
		}
		add( "floor_content", "mobs=" + mobs + " loot=" + loot );
	}

	//what every hero carries (also worn): together with the uses it shows what was found and consumed
	private static void inventory(){
		for (Hero h : Party.heroes){
			TreeMap<String, Integer> items = new TreeMap<>();
			for (Item item : h.belongings) count( items, itemId( item ), item.quantity() );
			add( "inventory", "hero=" + id( h ) + " gold=" + Dungeon.gold + " energy=" + Dungeon.energy + " items=" + items );
		}
	}

	private static void count( TreeMap<String, Integer> map, String key, int n ){
		Integer sum = map.get( key );
		map.put( key, (sum == null ? 0 : sum) + n );
	}

	//an action with an item: drinking, eating, reading, zapping, throwing, equipping ...
	public static synchronized void use( Hero hero, Item item, String action ){
		if (!active() || !Party.heroes.contains( hero )) return;
		add( "use", "hero=" + id( hero ) + " item=" + itemId( item ) + " action=" + action
				+ " quantity=" + item.quantity() + " hp=" + hero.HP + "/" + hero.HT );
	}

	public static synchronized void talent( Hero hero, Talent talent ){
		if (!active() || !Party.heroes.contains( hero )) return;
		add( "talent", "hero=" + id( hero ) + " talent=" + talent.name() + " points=" + hero.pointsInTalent( talent ) );
	}

	private static String itemId( Item item ){
		return item == null ? "-" : item.getClass().getSimpleName() + "+" + item.buffedLvl();
	}

	//what happened on the current floor so far
	public static synchronized void summary( String kind ){
		if (!active() || floorDepth < 0) return;
		StringBuilder sb = new StringBuilder( "floor=" + floorDepth + (floorBranch != 0 ? "/" + floorBranch : "") );
		sb.append( " turns=" ).append( Math.round( gameTime() - floorStart ) );
		sb.append( " seconds=" ).append( (System.currentTimeMillis() - floorStartReal) / 1000 );
		for (Hero h : Party.heroes){
			HeroStats s = statsOf( h );
			sb.append( ' ' ).append( id( h ) ).append( ":dealt=" ).append( s.dealt ).append( ",taken=" ).append( s.taken )
					.append( ",shielded=" ).append( s.shielded ).append( ",healed=" ).append( s.healed ).append( ",attacks=" ).append( s.attacks )
					.append( ",hits=" ).append( s.hits ).append( ",dodged=" ).append( s.dodged )
					.append( ",kills=" ).append( s.kills ).append( ",downs=" ).append( s.downs )
					.append( ",revives=" ).append( s.revives ).append( ",lowest_hp=" ).append( s.lowestHp ).append( '%' );
		}
		sb.append( " damage_by=" ).append( damageBySource );
		add( kind, sb.toString() );
		if (!kind.equals( "summary" )){
			stats.clear();
			damageBySource.clear();
		}
	}

	public static void damage( Char target, Object src, int dmg, int shielded ){
		syncHealth( target );
		if (dmg <= 0 && shielded <= 0) return;
		gameLogLine( target, src, dmg, shielded );
		if (!active()) return;
		synchronized (BalanceLog.class){
			Hero by = CoopState.sourceHero( src );
			String source = sourceId( src );
			add( "damage", "src=" + source + (by != null ? " by=" + id( by ) : "") + " target=" + id( target )
					+ " dmg=" + dmg + " shielded=" + shielded + " hp=" + Math.max( 0, target.HP ) + "/" + target.HT );
			if (by != null && !(target instanceof Hero)) statsOf( by ).dealt += dmg;
			if (target instanceof Hero && Party.heroes.contains( target )){
				HeroStats s = statsOf( (Hero) target );
				s.taken += dmg;
				s.shielded += shielded;
				s.lowestHp = Math.min( s.lowestHp, Math.max( 0, target.HP ) * 100 / Math.max( 1, target.HT ) );
				Integer sum = damageBySource.get( source );
				damageBySource.put( source, (sum == null ? 0 : sum) + dmg );
			}
		}
	}

	//health can rise in many places of the game, not all of them say so. So the health of every character is
	//compared after each act, which catches all of them with the amount that really was gained
	private static final HashMap<Integer, Integer> knownHealth = new HashMap<>();

	//actor thread, after an act
	public static void watchHealing(){
		if (!active() || Dungeon.level == null) return;
		for (Char ch : Actor.chars()){
			Integer before = knownHealth.get( ch.id() );
			knownHealth.put( ch.id(), ch.HP );
			if (before != null && ch.HP > before) healed( ch, ch.HP - before );
		}
	}

	//health which changed for another reason (damage, a level up, getting up again), no healing
	public static void syncHealth( Char ch ){
		if (active()) knownHealth.put( ch.id(), Math.max( 0, ch.HP ) );
	}

	//the ordinary regeneration over time: only for the evaluation, it would flood the game log
	public static void regenerated( Char ch, int amount ){
		if (!active() || amount <= 0) return;
		Integer before = knownHealth.get( ch.id() );
		if (before != null) knownHealth.put( ch.id(), before + amount );
		synchronized (BalanceLog.class){
			add( "heal", "target=" + id( ch ) + " amount=" + amount + " cause=Regeneration hp=" + ch.HP + "/" + ch.HT );
			if (ch instanceof Hero && Party.heroes.contains( ch )) statsOf( (Hero) ch ).healed += amount;
		}
	}

	private static void healed( Char ch, int amount ){
		//the buff which is acting on this character, if it is one (regeneration, a healing potion...)
		Actor acting = Actor.actingActor();
		Buff cause = acting instanceof Buff && ((Buff) acting).target == ch ? (Buff) acting : null;
		boolean hero = ch instanceof Hero && Party.heroes.contains( ch );
		if (hero || (ch.pos >= 0 && ch.pos < Dungeon.level.length() && Dungeon.level.heroFOV[ch.pos])){
			String causeName = cause == null ? Messages.NO_TEXT_FOUND : Messages.get( cause, "name" );
			String text = causeName.equals( Messages.NO_TEXT_FOUND )
					? Messages.get( BalanceLog.class, "healed", name( ch ), amount )
					: Messages.get( BalanceLog.class, "healed_by", name( ch ), amount, Messages.titleCase( causeName ) );
			GLog.p( CoopUI.systemLog( text ) );
		}
		synchronized (BalanceLog.class){
			add( "heal", "target=" + id( ch ) + " amount=" + amount + " cause=" + (cause == null ? "-" : cause.getClass().getSimpleName())
					+ " hp=" + ch.HP + "/" + ch.HT );
			if (hero) statsOf( (Hero) ch ).healed += amount;
		}
	}

	public static synchronized void attack( Char attacker, Char defender, boolean hit ){
		if (!active()) return;
		add( hit ? "hit" : "miss", "attacker=" + id( attacker ) + " defender=" + id( defender ) );
		if (attacker instanceof Hero && Party.heroes.contains( attacker )){
			HeroStats s = statsOf( (Hero) attacker );
			s.attacks++;
			if (hit) s.hits++;
		}
		if (!hit && defender instanceof Hero && Party.heroes.contains( defender )) statsOf( (Hero) defender ).dodged++;
	}

	public static synchronized void kill( Mob mob, Object cause ){
		if (!active()) return;
		Hero by = CoopState.sourceHero( cause );
		add( "kill", "mob=" + id( mob ) + " cause=" + sourceId( cause ) + (by != null ? " by=" + id( by ) : "")
				+ " max_hp=" + mob.HT + " exp=" + mob.EXP );
		if (by != null) statsOf( by ).kills++;
	}

	public static synchronized void down( Hero hero, Object cause ){
		if (!active()) return;
		add( "down", "hero=" + id( hero ) + " cause=" + sourceId( cause ) );
		statsOf( hero ).downs++;
	}

	public static synchronized void revive( Hero hero, Hero reviver ){
		if (!active()) return;
		add( "revive", "hero=" + id( hero ) + " by=" + id( reviver ) + " hp=" + hero.HP + "/" + hero.HT );
		if (reviver != null) statsOf( reviver ).revives++;
	}

	public static synchronized void levelUp( Hero hero ){
		if (!active()) return;
		add( "level_up", "hero=" + id( hero ) + " lvl=" + hero.lvl );
	}

	public static synchronized void gameOver( Object cause ){
		if (!active()) return;
		add( "game_over", "cause=" + sourceId( cause ) );
		inventory();
		summary( "floor_end" );
	}

	private static void readPrevious(){
		if (previousRead) return;
		previousRead = true;
		try {
			FileHandle f = Gdx.files.local( FILE );
			if (f.exists()) previous = f.readString( "UTF-8" );
		} catch (Exception e){
			previous = null;
		}
	}

	private static synchronized String currentText(){
		StringBuilder sb = new StringBuilder();
		for (String l : lines) sb.append( l ).append( '\n' );
		return sb.toString();
	}

	//for the test scripts
	public static synchronized String lastLines( String kind ){
		StringBuilder sb = new StringBuilder();
		int found = 0;
		for (java.util.Iterator<String> it = lines.descendingIterator(); it.hasNext() && found < 3; ){
			String l = it.next();
			if (kind.isEmpty() || l.contains( " " + kind + " " )){
				sb.append( l ).append( " | " );
				found++;
			}
		}
		return sb.toString();
	}

	public static void save(){
		try {
			readPrevious();
			Gdx.files.local( FILE ).writeString( currentText(), false, "UTF-8" );
		} catch (Exception e){
			//the log must never get in the way
		}
	}

	//for the debug log, with what happened on the current floor up to now
	public static String text(){
		readPrevious();
		summary( "summary" );
		StringBuilder sb = new StringBuilder();
		sb.append( "\n--- balance, this session ---\n" ).append( currentText() );
		if (previous != null && !previous.isEmpty()){
			sb.append( "\n--- balance, session before ---\n" ).append( previous );
		}
		return sb.toString();
	}

	// --- the game log

	private static void gameLogLine( Char target, Object src, int dmg, int shielded ){
		//nothing about enemies out of sight, they stay a surprise
		boolean own = (target instanceof Hero && Party.heroes.contains( target )) || CoopState.sourceHero( src ) != null;
		if (!own && (Dungeon.level == null || target.pos < 0 || target.pos >= Dungeon.level.length()
				|| !Dungeon.level.heroFOV[target.pos])) return;
		//damage() calls this after the health was taken
		int left = Math.max( 0, target.HP );
		String text = shielded > 0
				? Messages.get( BalanceLog.class, "damage_shield", name( src ), name( target ), dmg, shielded, left )
				: Messages.get( BalanceLog.class, "damage", name( src ), name( target ), dmg, left );
		GLog.i( CoopUI.systemLog( text ) );
	}

	private static String name( Object src ){
		if (src instanceof Hero && Party.heroes.contains( src )){
			return Party.isCoop() ? CoopUI.logName( (Hero) src ) : Messages.titleCase( ((Hero) src).name() );
		}
		if (src instanceof Char) return Messages.titleCase( ((Char) src).name() );
		if (src instanceof Item) return Messages.titleCase( ((Item) src).name() );
		if (src instanceof Trap) return Messages.titleCase( ((Trap) src).name() );
		//classes which stand for something (a bolt of a mob, a buff...), the outer class has the name
		Class<?> c = src instanceof Class ? (Class<?>) src : src.getClass();
		for (Class<?> k = c; k != null; k = k.getEnclosingClass()){
			String name = Messages.get( k, "name" );
			if (!name.equals( Messages.NO_TEXT_FOUND )) return Messages.titleCase( name );
		}
		return c.getSimpleName();
	}
}
