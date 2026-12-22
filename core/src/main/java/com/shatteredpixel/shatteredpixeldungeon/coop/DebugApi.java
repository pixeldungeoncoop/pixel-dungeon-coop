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

import com.shatteredpixel.shatteredpixeldungeon.levels.Terrain;
import com.shatteredpixel.shatteredpixeldungeon.journal.Document;
import com.shatteredpixel.shatteredpixeldungeon.items.Waterskin;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetEvents;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.Armor;
import com.watabou.utils.PointF;
import com.watabou.noosa.Camera;
import com.watabou.utils.Point;
import com.watabou.input.PointerEvent;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndGameLog;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndCoopBalance;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.Statistics;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroAction;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Buff;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetHost;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.items.scrolls.ScrollOfTeleportation;
import com.shatteredpixel.shatteredpixeldungeon.levels.TideLevel;
import com.shatteredpixel.shatteredpixeldungeon.levels.Level;
import com.shatteredpixel.shatteredpixeldungeon.levels.PrisonBossLevel;
import com.shatteredpixel.shatteredpixeldungeon.scenes.InterlevelScene;
import com.shatteredpixel.shatteredpixeldungeon.plants.Swiftthistle;
import com.watabou.utils.Reflection;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.Net;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetBag;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetChat;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetClient;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.Button;
import com.shatteredpixel.shatteredpixeldungeon.ui.PingButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.StyledButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import com.watabou.noosa.Game;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.Group;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Testing only: drives the game from a script instead of clicking on the screen. Off unless the desktop
 * build is started with -Dspd.coop.debugport=PORT, then it listens on 127.0.0.1 only. One command per
 * line, one answer line each (e.g. with "nc 127.0.0.1 PORT"):
 *   state                  heroes, turn, actions, ping and backpack as one line
 *   buttons                the labels of all clickable buttons on the screen, equal ones numbered (#1, #2 ...)
 *   click TEXT[#N]         clicks the first (or N-th) button whose label contains TEXT
 *   tap CELL | rel DX DY   a tap on a cell, or relative to the own hero
 *   ping CELL | chat TEXT  point at a cell / write to the partner, like the buttons do
 *   ff on|off | resume     fast forward, the resume button
 *   info                   the own hero's surroundings: entrance, exit, nearest enemy, item, unexplored cell (for scripts
 *                          which play, see tools/coop-test/play_level.py)
 *   skip CELL              leaves a target out of "info" for a minute
 *   hero N | world         one hero in detail / depth, gold, energy, time, boss phase and all mobs
 *   lastlog [N]            the last N game log lines (default 5), separated by " | "
 * Host only, while the game waits for input (to set up test situations):
 *   sethp N HP | place N CELL | down N   a hero's health / position / knocks it down
 *   give N CLASS [QTY]     an item for hero N, CLASS relative to ...items (e.g. potions.PotionOfHealing)
 *   spawn CLASS CELL       a mob, CLASS relative to ...actors.mobs (e.g. Rat)
 *   timebubble N TURNS     time stops for TURNS turns, like a swiftthistle under hero N
 *   clearmobs              removes all enemies of the level, so a test only meets the ones it spawns
 *   mobhp CELL HP [HT]     health (and maximum, default HP) of the mob on a cell, e.g. so that both heroes can hit it
 *   damage CELL DMG        hits the mob on a cell through its own damage(), bosses change their phase as usual
 *   gold N | energy N | descend [DEPTH]   sets the party's gold / alchemy energy / both heroes to the next (or given) depth
 *   item ID [ACTION]       uses an item of the own hero like its menu does (also on the client)
 *   answer | rest          answers the window in front like the autopilot / waits a turn
 *   bag | close            opens the backpack / closes all windows like the back key
 */
public class DebugApi {

	public static void startIfEnabled(){
		int port = Integer.getInteger( "spd.coop.debugport", 0 );
		if (port <= 0) return;
		Thread t = new Thread( () -> {
			try (ServerSocket server = new ServerSocket( port, 4, InetAddress.getLoopbackAddress() )){
				while (true){
					//one thread per connection, a script may keep its connection open while others ask
					Socket s = server.accept();
					Thread c = new Thread( () -> serve( s ), "debug api client" );
					c.setDaemon( true );
					c.start();
				}
			} catch (Exception e){
				Net.debug( "debug api stopped: " + e );
			}
		}, "debug api" );
		t.setDaemon( true );
		t.start();
	}

	private static void serve( Socket s ){
		try (Socket socket = s){
			BufferedReader in = new BufferedReader( new InputStreamReader( socket.getInputStream(), StandardCharsets.UTF_8 ) );
			PrintWriter out = new PrintWriter( socket.getOutputStream(), true );
			String line;
			while ((line = in.readLine()) != null){
				out.println( run( line.trim() ) );
			}
		} catch (Exception e){
			Net.debug( "debug api: " + e );
		}
	}

	//runs a command on the render thread, where the game's input normally happens
	private static String run( String line ){
		if (line.isEmpty()) return "";
		final String[] result = { "timeout" };
		CountDownLatch done = new CountDownLatch( 1 );
		Game.runOnRenderThread( () -> {
			try {
				result[0] = execute( line );
			} catch (Exception e){
				result[0] = "error " + e;
			}
			done.countDown();
		} );
		try {
			done.await( 5, TimeUnit.SECONDS );
		} catch (InterruptedException e){
			return "interrupted";
		}
		return result[0];
	}

	private static String execute( String line ){
		String[] w = line.split( "\\s+", 2 );
		String cmd = w[0].toLowerCase( Locale.ROOT );
		String arg = w.length > 1 ? w[1] : "";
		switch (cmd){
			case "state":
				return state();
			case "buttons":
				StringBuilder sb = new StringBuilder();
				ArrayList<String> seen = new ArrayList<>();
				for (Button b : buttons()){
					String l = label( b );
					int n = 0;
					for (String s : seen) if (s.equals( l )) n++;
					seen.add( l );
					sb.append( l ).append( n > 0 || count( l ) > 1 ? "#" + n : "" ).append( " | " );
				}
				return sb.toString();
			case "click":
				int nth = 0;
				int hash = arg.lastIndexOf( '#' );
				if (hash >= 0 && arg.substring( hash + 1 ).matches( "\\d+" )){
					nth = Integer.parseInt( arg.substring( hash + 1 ) );
					arg = arg.substring( 0, hash );
				}
				for (Button b : buttons()){
					if (label( b ).toLowerCase( Locale.ROOT ).contains( arg.toLowerCase( Locale.ROOT ) ) && nth-- == 0){
						click( b );
						return "ok " + label( b );
					}
				}
				return "no button " + arg;
			case "tap":
				GameScene.handleCell( Integer.parseInt( arg ) );
				return "ok";
			case "rel":
				String[] d = arg.split( "\\s+" );
				Hero me = Party.viewer();
				int cell = me.pos + Integer.parseInt( d[0] ) + Integer.parseInt( d[1] ) * Dungeon.level.width();
				GameScene.handleCell( cell );
				return "ok " + cell;
			case "ping":
				PingButton.choose();
				GameScene.handleCell( Integer.parseInt( arg ) );
				return "ok";
			case "chat":
				NetChat.sendChat( arg );
				return "ok";
			case "ff":
				CoopRules.setFastForward( arg.equals( "on" ) );
				return "ok";
			case "resume":
				CoopInput.resume();
				return "ok";
			case "info":
				return info();
			case "skip":
				AutoPilot.skip( Integer.parseInt( arg ) );
				return "ok";
			case "answer":
				return AutoPilot.answerWindows( Party.viewer() ) ? "answered" : "none";
			case "rest":
				CoopInput.rest( false );
				return "ok";
			case "hero":
				return hero( Party.get( Integer.parseInt( arg.trim() ) ) );
			case "world":
				return world();
			case "lastlog":
				return DebugLog.lastGameLog( arg.trim().isEmpty() ? 5 : Integer.parseInt( arg.trim() ) );
			case "item":
				String[] ia = arg.trim().split( "\\s+" );
				Item it = CoopInput.findItem( Party.viewer(), Integer.parseInt( ia[0] ) );
				if (it == null) return "no item " + ia[0];
				CoopInput.item( it, ia.length > 1 ? ia[1] : null );
				return "ok " + it.getClass().getSimpleName();
			case "sethp": case "place": case "down": case "give": case "spawn": case "mobhp": case "damage": case "clearmobs": case "pot": case "timebubble": case "gold": case "energy": case "descend": case "testlevel":
				if (!Net.isHost() && Net.isOnline()) return "host only";
				if (!Actor.threadWaiting()) return "busy";
				String r = setup( cmd, arg.trim().split( "\\s+" ) );
				for (Hero h : Party.heroes) h.refreshVisibleEnemies();
				Dungeon.observe();
				GameScene.updateFog();
				if (Net.isHost()) NetHost.markDirty();
				return r;
			case "balance":
				//the values of the running game, or the one given
				StringBuilder bal = new StringBuilder();
				for (BalanceParam p : BalanceParam.values()){
					if (arg.isEmpty() || p.key().contains( arg.trim().toLowerCase() )){
						bal.append( p.key() ).append( '=' ).append( p.get() ).append( ' ' );
					}
				}
				return bal.toString();
			case "evstats":
				synchronized (NetEvents.applied){
					return NetEvents.applied.toString();
				}
			case "camera":
				//where the camera looks, and whether the player moved it by hand
				return "scroll=" + Math.round( Camera.main.scroll.x ) + "," + Math.round( Camera.main.scroll.y )
						+ " userMoved=" + Camera.main.userMoved;
			case "shift":
				//like dragging the map with a finger
				String[] sa = arg.trim().split( "\\s+" );
				Camera.main.shift( new PointF( Float.parseFloat( sa[0] ), Float.parseFloat( sa[1] ) ) );
				return "ok";
			case "inscribe": {
				//inscribe N GLYPH: a glyph on the armor of hero N (relative to items.armor.glyphs)
				if (!Net.isHost() && Net.isOnline()) return "host only";
				String[] ia2 = arg.trim().split( "\\s+" );
				Hero ih = Party.get( Integer.parseInt( ia2[0] ) );
				Object glyph = Reflection.newInstance( Reflection.forName( "com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs." + ia2[1] ) );
				if (ih == null || ih.belongings.armor() == null || !(glyph instanceof Armor.Glyph)) return "no";
				ih.belongings.armor().inscribe( (Armor.Glyph) glyph );
				if (Net.isHost()) NetHost.markDirty();
				return "ok";
			}
			case "freeze":
				//stops the drawing for some seconds, to test HangWatch
				final int seconds = Integer.parseInt( arg.trim() );
				Game.runOnRenderThread( () -> {
					try { Thread.sleep( seconds * 1000L ); } catch (InterruptedException e) { }
				} );
				return "ok";
			case "dew": {
				//dew N [DROPS]: the dew in hero N's waterskin, filled with DROPS first
				String[] da = arg.trim().split( "\\s+" );
				Waterskin skin = Party.get( Integer.parseInt( da[0] ) ).belongings.getItem( Waterskin.class );
				if (skin == null) return "no waterskin";
				if (da.length > 1){
					skin.addDew( Integer.parseInt( da[1] ) );
					if (Net.isHost()) NetHost.markDirty();
				}
				return "dew=" + skin.volume();
			}
			case "recipes": {
				//how many pages of the alchemy guide this device knows
				int read = 0;
				for (String page : Document.ALCHEMY_GUIDE.pageNames()){
					if (Document.ALCHEMY_GUIDE.isPageRead( page )) read++;
				}
				return read + "/" + Document.ALCHEMY_GUIDE.pageNames().size();
			}
			case "ballog":
				//the last lines of the balance log, or those of one kind
				return BalanceLog.lastLines( arg.trim() );
			case "taplog":
				//a real tap on the game log, through the input queue
				Point point = GameScene.logTapPoint();
				if (point == null) return "no log";
				PointerEvent.addPointerEvent( new PointerEvent( point.x, point.y, 90, PointerEvent.Type.DOWN ) );
				PointerEvent.addPointerEvent( new PointerEvent( point.x, point.y, 90, PointerEvent.Type.UP ) );
				return "ok";
			case "wnd":
				//windows without a way through the buttons of a scene
				Window wnd = arg.trim().equals( "log" ) ? new WndGameLog() : new WndCoopBalance();
				ShatteredPixelDungeon.scene().addToFront( wnd );
				return "ok";
			case "bag":
				GameScene.show( new WndBag( Party.viewer().belongings.backpack ) );
				return "ok";
			case "close":
				for (Gizmo g : ShatteredPixelDungeon.scene().membersCopy()){
					//like the back key: a window of the host is closed there too
					if (g instanceof Window) ((Window) g).onBackPressed();
				}
				return "ok";
			default:
				return "unknown " + cmd;
		}
	}

	private static String state(){
		StringBuilder sb = new StringBuilder();
		sb.append( "scene=" ).append( ShatteredPixelDungeon.scene().getClass().getSimpleName() );
		sb.append( " net=" ).append( Net.mode ).append( " me=" ).append( Net.localHeroIndex );
		if (Net.isClient()) sb.append( " turn=" ).append( NetClient.currentTurn() );
		sb.append( " partnerTurn=" ).append( Net.partnerTurn() );
		sb.append( " ff=" ).append( SPDSettings.coopFastForward() );
		if (Party.inRun() && Dungeon.level != null){
			sb.append( " depth=" ).append( Dungeon.depth ).append( " w=" ).append( Dungeon.level.width() );
			sb.append( " ping=" ).append( NetChat.partnerPing() ).append( " partnerBag=" ).append( NetBag.partnerOpen() );
			for (Hero h : Party.heroes){
				sb.append( " | h" ).append( Party.indexOf( h ) ).append( ' ' ).append( h.heroClass )
						.append( " pos=" ).append( h.pos ).append( " hp=" ).append( h.HP ).append( '/' ).append( h.HT )
						.append( " lvl=" ).append( h.lvl ).append( " exp=" ).append( h.exp )
						.append( " ready=" ).append( h.ready ).append( " downed=" ).append( h.isDowned() )
						.append( " act=" ).append( action( h.curAction ) ).append( " last=" ).append( action( h.lastAction ) );
			}
		}
		StringBuilder wnd = new StringBuilder();
		for (Gizmo g : ShatteredPixelDungeon.scene().membersCopy()){
			if (g instanceof Window) wnd.append( g.getClass().getSimpleName() ).append( ',' );
		}
		if (wnd.length() > 0) sb.append( " | windows=" ).append( wnd );
		return sb.toString();
	}

	private static String info(){
		if (!Party.inRun() || Dungeon.level == null || !(ShatteredPixelDungeon.scene() instanceof GameScene)) return "none";
		Hero me = Party.viewer();
		Hero partner = Party.partnerOf( me );
		int[] dist = AutoPilot.distances( me );
		LevelTransition exit = Dungeon.level.getTransition( LevelTransition.Type.REGULAR_EXIT );
		int exitCell = exit != null ? exit.cell() : -1;
		LevelTransition entrance = Dungeon.level.getTransition( LevelTransition.Type.REGULAR_ENTRANCE );
		Mob seen = AutoPilot.nearestEnemy( me, true );
		Mob any = AutoPilot.nearestEnemy( me, false );
		int heap = AutoPilot.nearestHeap( me );
		return "depth=" + Dungeon.depth + " pos=" + me.pos + " hp=" + me.HP + "/" + me.HT
				+ " entrance=" + (entrance != null ? entrance.cell() : -1)
				+ " exit=" + exitCell + " exitDist=" + (exitCell >= 0 ? dist[exitCell] : -1)
				+ " enemy=" + mob( seen ) + " enemyAny=" + mob( any )
				+ " heap=" + heap + " unexplored=" + AutoPilot.nearestUnexplored( me )
				+ " partner=" + (partner != null ? partner.pos : -1)
				+ " partnerDowned=" + (partner != null && partner.isDowned())
				+ " partnerExitDist=" + (partner != null && exitCell >= 0 ? Dungeon.level.distance( partner.pos, exitCell ) : -1);
	}

	private static String setup( String cmd, String[] a ){
		switch (cmd){
			case "sethp":
				Party.get( Integer.parseInt( a[0] ) ).HP = Integer.parseInt( a[1] );
				return "ok";
			case "place":
				//the cell itself if it's free and walkable, otherwise the nearest one which is
				Hero ph = Party.get( Integer.parseInt( a[0] ) );
				int cell = Integer.parseInt( a[1] );
				if (!Dungeon.level.passable[cell] || (Actor.findChar( cell ) != null && Actor.findChar( cell ) != ph)){
					cell = CoopLevels.cellNear( Dungeon.level, cell, ph );
				}
				ScrollOfTeleportation.appear( ph, cell );
				return "ok " + cell;
			case "down":
				Hero h = Party.get( Integer.parseInt( a[0] ) );
				h.HP = 0;
				h.die( DebugApi.class );
				return "ok";
			case "give":
				Item item = (Item) Reflection.newInstance( Reflection.forName(
						"com.shatteredpixel.shatteredpixeldungeon." + (a[1].startsWith( "plants." ) ? "" : "items.") + a[1] ) );
				if (item == null) return "no item " + a[1];
				if (a.length > 2) item.quantity( Integer.parseInt( a[2] ) );
				//"raw": as found, unidentified and cursed
				if (a.length > 3 && a[3].equals( "raw" )) item.cursed = true;
				else item.identify();
				item.collect( Party.get( Integer.parseInt( a[0] ) ).belongings.backpack );
				Item.updateQuickslot();
				return "ok " + item.itemId();
			case "spawn":
				Mob m = (Mob) Reflection.newInstance( Reflection.forName(
						"com.shatteredpixel.shatteredpixeldungeon.actors.mobs." + a[0] ) );
				if (m == null) return "no mob " + a[0];
				int at = Integer.parseInt( a[1] );
				if (!Dungeon.level.passable[at] || Actor.findChar( at ) != null) at = CoopLevels.cellNear( Dungeon.level, at, null );
				m.pos = at;
				GameScene.add( m );
				return "ok " + m.id();
			case "timebubble":
				Buff.affect( Party.get( Integer.parseInt( a[0] ) ), Swiftthistle.TimeBubble.class ).reset( Integer.parseInt( a[1] ) );
				return "ok";
			case "clearmobs":
				int n = 0;
				for (Mob mob : Dungeon.level.mobs.toArray( new Mob[0] )){
					if (mob.alignment != Char.Alignment.ENEMY) continue;
					mob.destroy();
					if (mob.sprite != null) mob.sprite.killAndErase();
					n++;
				}
				return "ok " + n;
			case "mobhp":
				Char ch = Actor.findChar( Integer.parseInt( a[0] ) );
				if (!(ch instanceof Mob)) return "no mob";
				ch.HP = Integer.parseInt( a[1] );
				ch.HT = a.length > 2 ? Integer.parseInt( a[2] ) : ch.HP;
				return "ok";
			case "damage":
				//through the mob's own damage(), so bosses change their phase like after a hit
				Char victim = Actor.findChar( Integer.parseInt( a[0] ) );
				if (!(victim instanceof Mob)) return "no mob";
				victim.damage( Integer.parseInt( a[1] ), DebugApi.class );
				return "ok " + victim.HP;
			case "gold":
				Dungeon.gold = Integer.parseInt( a[0] );
				return "ok";
			case "energy":
				Dungeon.energy = Integer.parseInt( a[0] );
				return "ok";
			case "pot": {
				int potCell = Integer.parseInt( a[0] );
				Level.set( potCell, Terrain.ALCHEMY );
				GameScene.updateMap( potCell );
				return "ok";
			}
			case "testlevel":
				TideLevel.enter();
				return "ok";
			case "descend":
				LevelTransition exit = Dungeon.level.getTransition( LevelTransition.Type.REGULAR_EXIT );
				//optionally straight to a deeper floor, e.g. a boss floor; also from floors without a usable exit
				//(a boss arena): the transition starts where the hero stands
				if ((a.length > 0 && !a[0].isEmpty()) || exit == null){
					int depth = a.length > 0 && !a[0].isEmpty() ? Integer.parseInt( a[0] ) : Dungeon.depth + 1;
					//a second number is the branch, e.g. "descend 11 1" for the mine of the blacksmith
					int branch = a.length > 1 ? Integer.parseInt( a[1] ) : 0;
					exit = new LevelTransition( Dungeon.level, exit != null ? exit.cell() : Party.viewer().pos,
							LevelTransition.Type.REGULAR_EXIT, depth, branch, LevelTransition.Type.REGULAR_ENTRANCE );
				}
				Level.beforeTransition();
				Party.transitionLeader = Party.viewer();
				InterlevelScene.curTransition = exit;
				InterlevelScene.mode = InterlevelScene.Mode.DESCEND;
				Game.switchScene( InterlevelScene.class );
				return "ok";
		}
		return "unknown " + cmd;
	}

	private static String hero( Hero h ){
		if (h == null) return "none";
		StringBuilder sb = new StringBuilder( "h" + Party.indexOf( h ) + " " + h.heroClass + " pos=" + h.pos
				+ " hp=" + h.HP + "/" + h.HT + " shield=" + h.shielding() + " lvl=" + h.lvl + " exp=" + h.exp
				+ " str=" + h.STR() + " alive=" + h.isAlive() + " downed=" + h.isDowned() + " ready=" + h.ready
				+ " time=" + h.cooldown() + " buffs=" );
		for (Buff b : h.buffs()) sb.append( b.getClass().getSimpleName() ).append( ',' );
		sb.append( " items=" );
		for (Item i : h.belongings) sb.append( i.getClass().getSimpleName() ).append( 'x' ).append( i.quantity() )
				.append( '#' ).append( i.itemId() ).append( ',' );
		return sb.toString();
	}

	private static String world(){
		if (!Party.inRun() || Dungeon.level == null) return "none";
		StringBuilder sb = new StringBuilder( "depth=" + Dungeon.depth + " gold=" + Dungeon.gold + " energy=" + Dungeon.energy
				//game time: saving moves the actors' time into Statistics.duration
				+ " now=" + Actor.now() + " time=" + (Statistics.duration + Actor.now())
				+ (Dungeon.level instanceof PrisonBossLevel ? " boss=" + ((PrisonBossLevel) Dungeon.level).state() : "")
				+ " mobs=" );
		for (Mob m : Dungeon.level.mobs.toArray( new Mob[0] )){
			sb.append( m.getClass().getSimpleName() ).append( '@' ).append( m.pos ).append( ':' ).append( m.HP )
					.append( '/' ).append( m.HT ).append( ':' ).append( m.alignment ).append( '[' );
			for (Buff b : m.buffs()) sb.append( b.getClass().getSimpleName() ).append( ';' );
			sb.append( "]" );
			if (m.sprite != null) sb.append( "pose=" ).append( m.sprite.pose() ).append( m.sprite.flipHorizontal ? "<" : ">" );
			sb.append( "," );
		}
		return sb.toString();
	}

	private static String mob( Mob m ){
		return m == null ? "-" : m.pos + ":" + m.HP + ":" + m.getClass().getSimpleName();
	}

	private static String action( HeroAction a ){
		return a == null ? "-" : a.getClass().getSimpleName() + "@" + a.dst;
	}

	private static ArrayList<Button> buttons(){
		ArrayList<Button> result = new ArrayList<>();
		collect( ShatteredPixelDungeon.scene(), result );
		//windows in front first
		ArrayList<Button> front = new ArrayList<>();
		for (Button b : result) if (inWindow( b )) front.add( b );
		result.removeAll( front );
		front.addAll( result );
		return front;
	}

	private static void collect( Group g, ArrayList<Button> into ){
		for (Gizmo m : g.membersCopy()){
			if (m == null || !m.visible || !m.active) continue;
			if (m instanceof Button) into.add( (Button) m );
			if (m instanceof Group) collect( (Group) m, into );
		}
	}

	private static int count( String label ){
		int n = 0;
		for (Button b : buttons()) if (label( b ).equals( label )) n++;
		return n;
	}

	private static boolean inWindow( Gizmo g ){
		for (Group p = g.parent; p != null; p = p.parent){
			if (p instanceof Window) return true;
		}
		return false;
	}

	private static String label( Button b ){
		if (b instanceof StyledButton && !((StyledButton) b).text().isEmpty()) return ((StyledButton) b).text();
		return b.getClass().getSimpleName().isEmpty() ? b.getClass().getSuperclass().getSimpleName() : b.getClass().getSimpleName();
	}

	private static void click( Button b ) {
		try {
			Method m = Button.class.getDeclaredMethod( "onClick" );
			m.setAccessible( true );
			m.invoke( b );
		} catch (Exception e){
			throw new RuntimeException( e );
		}
	}
}
