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
package com.shatteredpixel.shatteredpixeldungeon.levels;

import com.shatteredpixel.shatteredpixeldungeon.coop.BalanceParam;
import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.BellJelly;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.PearlClam;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.SiltShepherd;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.TideCrab;
import com.shatteredpixel.shatteredpixeldungeon.coop.CoopBalance;
import com.shatteredpixel.shatteredpixeldungeon.coop.Party;
import com.shatteredpixel.shatteredpixeldungeon.items.Generator;
import com.shatteredpixel.shatteredpixeldungeon.items.Gold;
import com.shatteredpixel.shatteredpixeldungeon.levels.features.LevelTransition;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.InterlevelScene;
import com.shatteredpixel.shatteredpixeldungeon.tiles.CustomTilemap;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.watabou.noosa.Game;
import com.watabou.noosa.Image;
import com.watabou.noosa.Tilemap;
import com.watabou.noosa.audio.Music;
import com.watabou.noosa.audio.Sample;
import com.watabou.utils.Bundle;
import com.watabou.utils.Random;

/**
 * The tide cistern, an experimental floor which isn't part of the main game: it is only reached
 * through "Experimental" in the main menu or the test entry of debug builds (WndGame, DebugApi "testlevel").
 * Both stairs lead back.
 *
 * A round cistern in terraces with a gallery around it and four chambers in the corners, with a tileset
 * of its own. Every 40 turns the water rises in three steps, ring by ring from the middle, stays for a
 * while and falls again. The slate floods first, then the weed, then the sand, the gallery stays dry. The
 * enemies depend on the water (see their classes).
 */
public class TideLevel extends Level {

	//a branch of its own, so the floor of the main game at the same depth stays untouched
	public static final int BRANCH = 9;

	private static final int STAGES = 3;
	//turns until the first flood after arriving, however long the low tide is
	private static final int FIRST_FLOOD = 12;

	//a stage from which on the water reaches a cell, 0 for cells it never reaches
	private int[] tideRank;
	//what is below the water, -1 for cells which aren't flooded
	private int[] dryTerrain;
	private int tideClock = 0;
	private int tideStage = 0;
	//turns until the water which a silt shepherd called drains again
	private int calledWater = 0;
	private int driftLeft = BalanceParam.TIDE_DRIFT_COUNT.get();

	{
		color1 = 0x3c6a76;
		color2 = 0x4a8a99;
	}

	//the next new game starts on this floor ("Experimental" in the main menu)
	public static boolean startThere = false;

	public static void enter(){
		LevelTransition transition = new LevelTransition( Dungeon.level, Party.viewer().pos,
				LevelTransition.Type.REGULAR_EXIT, Dungeon.depth, BRANCH, LevelTransition.Type.REGULAR_ENTRANCE );
		Level.beforeTransition();
		Party.transitionLeader = Party.viewer();
		InterlevelScene.curTransition = transition;
		InterlevelScene.mode = InterlevelScene.Mode.DESCEND;
		Game.switchScene( InterlevelScene.class );
	}

	public static int stage(){
		return Dungeon.level instanceof TideLevel ? ((TideLevel) Dungeon.level).tideStage : 0;
	}

	@Override
	public void playLevelMusic() {
		Music.INSTANCE.play( Assets.Music.SEWERS_TENSE, true );
	}

	@Override
	public String tilesTex() {
		return Assets.Environment.TILES_CISTERN;
	}

	@Override
	public String waterTex() {
		return Assets.Environment.WATER_CISTERN;
	}

	private static final int SIZE   = 45;
	private static final int CENTER = SIZE / 2;

	//radii of the rings
	private static final float POOL    = 4.5f;
	private static final float RING_1  = 8.5f;
	private static final float RING_2  = 12.5f;
	private static final float RING_3  = 16f;
	private static final float WALL    = 17.5f;
	private static final float GALLERY = 20.5f;

	private static final int ROOM = 7;

	private float radius( int x, int y ){
		return (float) Math.hypot( x - CENTER, y - CENTER );
	}

	private void fill( int x, int y, int w, int h, int terrain ){
		for (int i = x; i < x + w; i++){
			for (int j = y; j < y + h; j++){
				map[i + j * width()] = terrain;
			}
		}
	}

	@Override
	protected boolean build() {
		setSize( SIZE, SIZE );
		java.util.Arrays.fill( map, Terrain.WALL );
		//from an earlier attempt, see everythingReachable
		transitions.clear();
		customTerrain.clear();

		tideRank = new int[length()];
		dryTerrain = new int[length()];
		java.util.Arrays.fill( dryTerrain, -1 );
		tideClock = Math.max( 0, BalanceParam.TIDE_EBB.get() - FIRST_FLOOD );

		//the terraces aren't perfect circles: old masonry, worn by the water
		float wobblePhase = Random.Float( 6.28f );
		for (int y = 1; y < height() - 1; y++){
			for (int x = 1; x < width() - 1; x++){
				float r = radius( x, y );
				float angle = (float) Math.atan2( y - CENTER, x - CENTER );
				float t = r + 0.8f * (float) Math.sin( 3 * angle + wobblePhase );
				int cell = x + y * width();
				if (r <= 1.5f){
					map[cell] = Terrain.EMPTY_SP;
				} else if (r <= POOL){
					map[cell] = Terrain.WATER;
				} else if (t <= RING_1){
					map[cell] = Terrain.EMPTY_DECO;
					tideRank[cell] = 1;
				} else if (t <= RING_2){
					map[cell] = Terrain.EMBERS;
					tideRank[cell] = 2;
				} else if (r <= RING_3){
					map[cell] = Terrain.EMPTY;
					tideRank[cell] = 3;
				} else if (r > WALL && r <= GALLERY){
					map[cell] = Random.Int( 6 ) == 0 ? Terrain.GRASS : Terrain.EMPTY_SP;
				}
			}
		}

		//arches through the wall between the terraces and the gallery
		int arches = 8;
		float archOffset = Random.Float( 6.28f );
		for (int i = 0; i < arches; i++){
			float angle = archOffset + i * 6.283f / arches;
			for (float r = RING_3 - 1; r <= WALL + 1; r += 0.5f){
				for (int side = -1; side <= 1; side++){
					int x = Math.round( CENTER + r * (float) Math.cos( angle ) - side * (float) Math.sin( angle ) );
					int y = Math.round( CENTER + r * (float) Math.sin( angle ) + side * (float) Math.cos( angle ) );
					int cell = x + y * width();
					if (map[cell] == Terrain.WALL) map[cell] = Terrain.EMPTY_SP;
				}
			}
		}

		//paved ways from each arch down to the pool, they flood like the terrace they cross
		for (int i = 0; i < arches; i++){
			float angle = archOffset + i * 6.283f / arches;
			for (float r = POOL; r < RING_3; r += 0.5f){
				for (int side = 0; side <= 1; side++){
					int x = Math.round( CENTER + r * (float) Math.cos( angle ) - side * (float) Math.sin( angle ) );
					int y = Math.round( CENTER + r * (float) Math.sin( angle ) + side * (float) Math.cos( angle ) );
					int cell = x + y * width();
					if (tideRank[cell] > 0) map[cell] = Terrain.EMPTY_SP;
				}
			}
		}

		//what the water leaves lying around: pools, coral beds, drifts of sand
		paintPatches( Terrain.WATER, 7, 2 );
		paintPatches( Terrain.GRASS, 9, 2 );
		paintPatches( Terrain.EMPTY, 8, 2 );

		//pillars on the terraces, they break the line of sight
		for (float[] ring : new float[][]{{ 10.5f, 8 }, { 14.5f, 12 }}){
			float offset = Random.Float( 6.28f );
			for (int i = 0; i < ring[1]; i++){
				float angle = offset + i * 6.283f / ring[1];
				int x = Math.round( CENTER + ring[0] * (float) Math.cos( angle ) );
				int y = Math.round( CENTER + ring[0] * (float) Math.sin( angle ) );
				map[x + y * width()] = Terrain.WALL;
				tideRank[x + y * width()] = 0;
			}
		}

		//the four chambers in the corners, connected to the gallery
		int far = SIZE - 2 - ROOM;
		int[][] rooms = {{ 2, 2 }, { far, 2 }, { 2, far }, { far, far }};
		for (int[] room : rooms){
			fill( room[0], room[1], ROOM, ROOM, Terrain.EMPTY_SP );
			int x = room[0] + ROOM / 2, y = room[1] + ROOM / 2;
			while (radius( x, y ) > GALLERY - 1){
				fill( x - 1, y - 1, 2, 2, Terrain.EMPTY_SP );
				x += x < CENTER ? 1 : -1;
				y += y < CENTER ? 1 : -1;
			}
		}

		//both stairs lead back to where the floor was entered
		int entranceCell = (2 + ROOM / 2) + (2 + ROOM / 2) * width();
		int exitCell = (far + ROOM / 2) + (far + ROOM / 2) * width();
		map[entranceCell] = Terrain.ENTRANCE;
		map[exitCell] = Terrain.EXIT;
		transitions.add( new LevelTransition( this, entranceCell, LevelTransition.Type.REGULAR_ENTRANCE,
				Dungeon.depth, 0, LevelTransition.Type.REGULAR_EXIT ) );
		transitions.add( new LevelTransition( this, exitCell, LevelTransition.Type.REGULAR_EXIT,
				Dungeon.depth, 0, LevelTransition.Type.REGULAR_EXIT ) );

		Blend blend = new Blend();
		blend.setRect( 0, 0, width(), height() );
		customTerrain.add( blend );

		return everythingReachable( entranceCell );
	}

	//small irregular spots on the terraces, not on the paved ways
	private void paintPatches( int terrain, int count, int size ){
		for (int i = 0; i < count; i++){
			int center;
			do {
				center = Random.Int( length() );
			} while (tideRank[center] == 0 || map[center] == Terrain.EMPTY_SP);
			for (int dx = -size; dx <= size; dx++){
				for (int dy = -size; dy <= size; dy++){
					int cell = center + dx + dy * width();
					if (cell >= 0 && cell < length() && tideRank[cell] > 0 && map[cell] != Terrain.EMPTY_SP
							&& dx * dx + dy * dy <= size * size + Random.Int( 2 )){
						map[cell] = terrain;
						//a pool holds its water at every tide
						if (terrain == Terrain.WATER) tideRank[cell] = 0;
					}
				}
			}
		}
	}

	//walls may close off a part by chance, the floor is built again then
	private boolean everythingReachable( int from ){
		boolean[] seen = new boolean[length()];
		int[] queue = new int[length()];
		int head = 0, tail = 0;
		queue[tail++] = from;
		seen[from] = true;
		while (head < tail){
			int cell = queue[head++];
			for (int offset : new int[]{ -1, 1, -width(), width() }){
				int next = cell + offset;
				if (next >= 0 && next < length() && !seen[next] && map[next] != Terrain.WALL){
					seen[next] = true;
					queue[tail++] = next;
				}
			}
		}
		for (int i = 0; i < length(); i++){
			if (map[i] != Terrain.WALL && !seen[i]) return false;
		}
		return true;
	}

	public int mobLimit() {
		return CoopBalance.scaleCount( BalanceParam.roll( BalanceParam.TIDE_MOBS_MIN, BalanceParam.TIDE_MOBS_MAX ) );
	}

	@Override
	public Mob createMob() {
		float[] shares = { BalanceParam.TIDE_WEIGHT_CRAB.get(), BalanceParam.TIDE_WEIGHT_JELLY.get(),
				BalanceParam.TIDE_WEIGHT_CLAM.get(), BalanceParam.TIDE_WEIGHT_SHEPHERD.get() };
		switch (Random.chances( shares )){
			case 0: default:
				return new TideCrab();
			case 1:
				return new BellJelly();
			case 2:
				return new PearlClam();
			case 3:
				return new SiltShepherd();
		}
	}

	private int randomFloorCell(){
		int cell;
		do {
			cell = Random.Int( length() );
		} while (!passable[cell] || solid[cell] || map[cell] == Terrain.ENTRANCE || map[cell] == Terrain.EXIT
				|| Actor.findChar( cell ) != null || findMob( cell ) != null);
		return cell;
	}

	@Override
	protected void createMobs() {
		int count = mobLimit();
		for (int i = 0; i < count; i++){
			Mob mob = createMob();
			int cell;
			do {
				cell = randomFloorCell();
			} while (distance( cell, entrance() ) < 12);
			mob.pos = cell;
			mobs.add( mob );
		}
	}

	//only own loot: the items of the main game (upgrades, keys...) are counted per floor
	@Override
	protected void createItems() {
		//in the pool's middle, and in the two chambers without stairs
		int far = SIZE - 2 - ROOM;
		drop( Generator.random(), CENTER + CENTER * width() );
		drop( Generator.random(), (far + ROOM / 2) + (2 + ROOM / 2) * width() );
		drop( Generator.random(), (2 + ROOM / 2) + (far + ROOM / 2) * width() );
		int items = BalanceParam.roll( BalanceParam.TIDE_ITEMS_MIN, BalanceParam.TIDE_ITEMS_MAX );
		for (int i = 0; i < items; i++){
			drop( Generator.random(), randomFloorCell() );
		}
	}

	@Override
	public int randomRespawnCell( Char ch ) {
		for (int tries = 0; tries < 100; tries++){
			int cell = randomFloorCell();
			if (!heroFOV[cell] && distance( cell, entrance() ) >= 8) return cell;
		}
		return -1;
	}

	@Override
	public Actor addRespawner() {
		Actor.add( new Tide() );
		return super.addRespawner();
	}

	private class Tide extends Actor {

		{
			actPriority = BUFF_PRIO;
		}

		@Override
		protected boolean act() {
			tick();
			spend( TICK );
			return true;
		}
	}

	private void tick(){
		//low tide, the water rises in steps, high tide, it falls in steps
		int step = BalanceParam.TIDE_STEP.get();
		int rising = BalanceParam.TIDE_EBB.get();
		int falling = rising + (STAGES - 1) * step + BalanceParam.TIDE_HIGH.get();
		int cycle = falling + (STAGES - 1) * step + 1;
		tideClock = (tideClock + 1) % cycle;

		if (calledWater > 0 && --calledWater == 0) drain();

		int rise = tideClock - rising;
		if (rise >= 0 && rise < STAGES * step && rise % step == 0){
			if (rise == 0){
				GLog.w( Messages.get( this, "rising" ) );
				Sample.INSTANCE.play( Assets.Sounds.WATER );
			}
			tideStage = rise / step + 1;
			flood();
		}

		int fall = tideClock - falling;
		if (fall >= 0 && fall < STAGES * step && fall % step == 0){
			if (fall == 0) GLog.i( Messages.get( this, "falling" ) );
			tideStage = STAGES - fall / step - 1;
			drain();
			if (tideStage == 0) leaveDriftwood();
		}
	}

	private void flood(){
		for (int i = 0; i < length(); i++){
			if (tideRank[i] > 0 && tideRank[i] <= tideStage) cover( i );
		}
	}

	private void cover( int cell ){
		if (dryTerrain[cell] != -1 || plants.get( cell ) != null) return;
		switch (map[cell]){
			case Terrain.EMPTY: case Terrain.EMPTY_DECO: case Terrain.GRASS: case Terrain.EMBERS:
			case Terrain.EMPTY_SP:
				dryTerrain[cell] = map[cell];
				Level.set( cell, Terrain.WATER, this );
				GameScene.updateMap( cell );
				break;
		}
	}

	//everything the water of the current stage doesn't reach falls dry, unless a shepherd holds it
	private void drain(){
		if (calledWater > 0) return;
		for (int i = 0; i < length(); i++){
			if (dryTerrain[i] == -1 || (tideRank[i] > 0 && tideRank[i] <= tideStage)) continue;
			if (map[i] == Terrain.WATER){
				Level.set( i, dryTerrain[i], this );
				GameScene.updateMap( i );
			}
			dryTerrain[i] = -1;
		}
	}

	//the ebb leaves something behind on the ground which was under water
	private void leaveDriftwood(){
		if (driftLeft <= 0) return;
		for (int tries = 0; tries < 50; tries++){
			int cell = Random.Int( length() );
			if (tideRank[cell] > 0 && passable[cell] && !avoid[cell] && !solid[cell] && heaps.get( cell ) == null){
				driftLeft--;
				drop( new Gold( BalanceParam.roll( BalanceParam.TIDE_DRIFT_GOLD_MIN, BalanceParam.TIDE_DRIFT_GOLD_MAX ) ), cell ).sprite.drop();
				GLog.p( Messages.get( this, "driftwood" ) );
				return;
			}
		}
	}

	//a silt shepherd calls the water to a place, whatever the tide
	public void callWater( int center, int radius ){
		for (int i = 0; i < length(); i++){
			if (distance( center, i ) <= radius) cover( i );
		}
		calledWater = BalanceParam.TIDE_CALLED_WATER.get();
	}

	@Override
	public String tileName( int tile ) {
		if (tile == Terrain.WATER) return Messages.get( this, "water_name" );
		if (tile == Terrain.EMBERS) return Messages.get( this, "weed_name" );
		return super.tileName( tile );
	}

	@Override
	public String tileDesc( int tile ) {
		if (tile == Terrain.WATER) return Messages.get( this, "water_desc" );
		if (tile == Terrain.EMBERS) return Messages.get( this, "weed_desc" );
		return super.tileDesc( tile );
	}

	//soft borders: a floor runs out over its neighbour, the order decides who runs over whom.
	//Water and walls have their own edges and take no part
	public static class Blend extends CustomTilemap {

		{
			texture = Assets.Environment.TIDE_BLEND;
		}

		private static final int COLS = 16;
		private int[] data;

		private static int floorType( int terrain ){
			switch (terrain){
				case Terrain.EMPTY_DECO:
					return 0;
				case Terrain.EMBERS:
					return 1;
				case Terrain.EMPTY: case Terrain.GRASS:
					return 2;
				case Terrain.EMPTY_SP:
					return 3;
				default:
					return -1;
			}
		}

		private int tileAt( int cell ){
			Level level = Dungeon.level;
			int own = floorType( level.map[cell] );
			if (own == -1) return 0;
			int w = level.width();
			int x = cell % w;
			int[] sides = { x > 0 ? cell - w : -1, x < w - 1 ? cell + 1 : -1,
					cell + w < level.length() ? cell + w : -1, cell - 1 };
			sides[0] = cell - w;
			if (x == 0) sides[3] = -1;
			int best = -1, mask = 0;
			for (int i = 0; i < sides.length; i++){
				if (sides[i] < 0 || sides[i] >= level.length()) continue;
				int other = floorType( level.map[sides[i]] );
				if (other <= own || other < best) continue;
				if (other > best){
					best = other;
					mask = 0;
				}
				mask |= 1 << i;
			}
			return best == -1 ? 0 : best * COLS + mask;
		}

		@Override
		public Tilemap create() {
			Tilemap v = super.create();
			data = new int[tileW * tileH];
			for (int i = 0; i < data.length; i++){
				data[i] = tileAt( i );
			}
			v.map( data, tileW );
			return v;
		}

		//the water changes a cell, which also changes the borders of the cells around it
		@Override
		protected boolean updateCell( int cell, int[] tiles ) {
			int w = Dungeon.level.width();
			for (int c : new int[]{ cell, cell - w, cell + 1, cell + w, cell - 1 }){
				if (c >= 0 && c < tiles.length) tiles[c] = tileAt( c );
			}
			return true;
		}

		@Override
		public Image image( int tileX, int tileY ) {
			return null;
		}
	}

	private static final String TIDE_RANK    = "tide_rank";
	private static final String DRY_TERRAIN  = "dry_terrain";
	private static final String TIDE_CLOCK   = "tide_clock";
	private static final String TIDE_STAGE   = "tide_stage";
	private static final String CALLED_WATER = "called_water";
	private static final String DRIFT_LEFT   = "drift_left";

	@Override
	public void storeInBundle( Bundle bundle ) {
		super.storeInBundle( bundle );
		bundle.put( TIDE_RANK, tideRank );
		bundle.put( DRY_TERRAIN, dryTerrain );
		bundle.put( TIDE_CLOCK, tideClock );
		bundle.put( TIDE_STAGE, tideStage );
		bundle.put( CALLED_WATER, calledWater );
		bundle.put( DRIFT_LEFT, driftLeft );
	}

	@Override
	public void restoreFromBundle( Bundle bundle ) {
		super.restoreFromBundle( bundle );
		tideRank = bundle.getIntArray( TIDE_RANK );
		dryTerrain = bundle.getIntArray( DRY_TERRAIN );
		tideClock = bundle.getInt( TIDE_CLOCK );
		tideStage = bundle.getInt( TIDE_STAGE );
		calledWater = bundle.getInt( CALLED_WATER );
		driftLeft = bundle.getInt( DRIFT_LEFT );
	}
}
