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

package com.shatteredpixel.shatteredpixeldungeon.sprites;

import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetEvents;
import com.watabou.noosa.particles.Emitter;
import com.shatteredpixel.shatteredpixeldungeon.effects.Speck;
import com.shatteredpixel.shatteredpixeldungeon.items.armor.glyphs.Swiftness;
import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.HeroDisguise;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.HeroClass;
import com.shatteredpixel.shatteredpixeldungeon.coop.Party;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.watabou.gltextures.SmartTexture;
import com.watabou.gltextures.TextureCache;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import com.watabou.noosa.Image;
import com.watabou.noosa.TextureFilm;
import com.watabou.utils.Callback;
import com.watabou.utils.PointF;
import com.watabou.utils.RectF;

public class HeroSprite extends CharSprite {
	
	private static final int FRAME_WIDTH	= 12;
	private static final int FRAME_HEIGHT	= 15;
	
	private static final int RUN_FRAMERATE	= 20;
	
	private static TextureFilm tiers;
	
	private Animation fly;
	private Animation read;

	public HeroSprite() {
		this( Party.first() );
	}

	public HeroSprite( Hero hero ) {
		super();
		
		texture( hero.heroClass.spritesheet() );
		ch = hero;
		updateArmor();
		
		link( hero );

		if (ch.isAlive())
			idle();
		else
			die();
	}

	public void disguise(HeroClass cls){
		texture( cls.spritesheet() );
		updateArmor();
	}
	
	public void updateArmor() {

		Hero hero = (Hero) ch;
		TextureFilm film = new TextureFilm( tiers(), hero.tier(), FRAME_WIDTH, FRAME_HEIGHT );
		
		idle = new Animation( 1, true );
		idle.frames( film, 0, 0, 0, 1, 0, 0, 1, 1 );
		
		run = new Animation( RUN_FRAMERATE, true );
		run.frames( film, 2, 3, 4, 5, 6, 7 );
		
		die = new Animation( 20, false );
		die.frames( film, 8, 9, 10, 11, 12, 11 );
		
		attack = new Animation( 15, false );
		attack.frames( film, 13, 14, 15, 0 );
		
		zap = attack.clone();
		
		operate = new Animation( 8, false );
		operate.frames( film, 16, 17, 16, 17 );
		
		fly = new Animation( 1, true );
		fly.frames( film, 18 );

		read = new Animation( 20, false );
		read.frames( film, 19, 20, 20, 20, 20, 20, 20, 20, 20, 19 );
		
		if (hero.isAlive())
			idle();
		else
			die();
	}
	
	@Override
	public void place( int p ) {
		super.place( p );
		if (!holdCamera && Game.scene() instanceof GameScene && followsCamera()) Camera.main.panFollow(this, 5f);
	}

	//online client: a new state of the host is shown, which by itself must not move the camera
	private boolean holdCamera = false;

	public void linkHoldingCamera( Char ch ){
		holdCamera = true;
		link( ch );
		holdCamera = false;
	}

	@Override
	public void move( int from, int to ) {
		super.move( from, to );
		if (ch != null && ch.flying) {
			play( fly );
		}
		if (followsCamera()) Camera.main.panFollow(this, 20f);
	}

	//coop: the camera follows the own hero, unless the player moved it away by hand (to look around in the partner's
	//turn); then it stays until the player points it somewhere, e.g. by tapping the own portrait
	private boolean followsCamera(){
		return isCameraTarget() && !(Party.isCoop() && Camera.main.userMoved);
	}

	//the camera follows the hero who is currently controlled on this device
	public boolean isCameraTarget(){
		return ch == null || ch == Party.viewer();
	}

	@Override
	public void revive() {
		super.revive();
		if (ch != null && ch.flying) {
			play( fly );
		}
	}

	@Override
	public void idle() {
		super.idle();
		if (ch != null && ch.flying) {
			play( fly );
		}
	}

	@Override
	public void jump( int from, int to, float height, float duration,  Callback callback ) {
		super.jump( from, to, height, duration, callback );
		play( fly );
		if (followsCamera()) Camera.main.panFollow(this, 20f);
	}

	public synchronized void read() {
		animCallback = new Callback() {
			@Override
			public void call() {
				idle();
				ch.onOperateComplete();
			}
		};
		play( read );
	}

	@Override
	public void bloodBurstA(PointF from, int damage) {
		//Does nothing.

		/*
		 * This is both for visual clarity, and also for content ratings regarding violence
		 * towards human characters. The heroes are the only human or human-like characters which
		 * participate in combat, so removing all blood associated with them is a simple way to
		 * reduce the violence rating of the game.
		 */
	}

	//coop: how long the hero hasn't moved
	private float stillFor = 0;

	@Override
	public void update() {
		sleeping = ch.isAlive() && ((Hero)ch).resting;

		//coop: a walk pauses while the partner has their turn, the hero doesn't keep running in place.
		//Between two steps of a walk there are only a few frames, they don't count.
		if (isMoving || curAnim != run) {
			stillFor = 0;
		} else if (Party.isCoop() && (stillFor += Game.elapsed) > 0.15f) {
			//in one step, see stopWalking(): the game's thread may start another animation right now
			synchronized (this) {
				if (!isMoving && curAnim == run) idle();
			}
		}

		super.update();

		//coop: the light of the swiftness glyph while no enemy is near, every device shows it for every hero
		//(alone it comes with each step, see Swiftness.speedBoost)
		if (Party.isCoop() && visible && ch.isAlive() && (swiftnessLight -= Game.elapsed) <= 0){
			swiftnessLight = 0.05f;
			if (Swiftness.showsLight( (Hero) ch )){
				Emitter e = emitter();
				//every device makes this light itself, it isn't sent along
				boolean wasMuted = NetEvents.muted;
				NetEvents.muted = true;
				if (e != null) e.startDelayed( Speck.factory( Speck.YELLOW_LIGHT ), 0.02f, 1, 0f );
				NetEvents.muted = wasMuted;
			}
		}
	}

	private float swiftnessLight = 0;
	
	public void sprint( float speed ) {
		run.delay = 1f / speed / RUN_FRAMERATE;
	}
	
	public static TextureFilm tiers() {
		if (tiers == null) {
			SmartTexture texture = TextureCache.get( Assets.Sprites.ROGUE );
			tiers = new TextureFilm( texture, texture.width, FRAME_HEIGHT );
		}
		
		return tiers;
	}

	public static Image avatar( Hero hero ){
		if (hero.buff(HeroDisguise.class) != null){
			return avatar(hero.buff(HeroDisguise.class).getDisguise(), hero.tier());
		} else {
			return avatar(hero.heroClass, hero.tier());
		}
	}
	
	public static Image avatar( HeroClass cl, int armorTier ) {
		
		RectF patch = tiers().get( armorTier );
		Image avatar = new Image( cl.spritesheet() );
		RectF frame = avatar.texture.uvRect( 1, 0, FRAME_WIDTH, FRAME_HEIGHT );
		frame.shift( patch.left, patch.top );
		avatar.frame( frame );
		
		return avatar;
	}
}
