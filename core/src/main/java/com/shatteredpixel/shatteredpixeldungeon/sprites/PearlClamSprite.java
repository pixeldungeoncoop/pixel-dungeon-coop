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

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.PearlClam;
import com.shatteredpixel.shatteredpixeldungeon.effects.MagicMissile;
import com.watabou.noosa.TextureFilm;
import com.watabou.noosa.audio.Sample;
import com.watabou.utils.Callback;

public class PearlClamSprite extends MobSprite {

	private final Animation closed;
	private final Animation open;
	private boolean shownOpen = false;

	public PearlClamSprite() {
		super();

		texture( Assets.Sprites.PEARL_CLAM );

		TextureFilm frames = new TextureFilm( texture, 16, 16 );

		closed = new Animation( 1, true );
		closed.frames( frames, 0 );

		open = new Animation( 3, true );
		open.frames( frames, 1, 2, 3, 2 );

		idle = closed;
		run = closed;

		attack = new Animation( 10, false );
		attack.frames( frames, 4, 4, 2 );

		zap = attack.clone();

		die = new Animation( 10, false );
		die.frames( frames, 5, 6, 7 );

		play( idle );
	}

	//follows the tide, also on the client's copy of the state
	@Override
	public void update() {
		super.update();
		boolean isOpen = PearlClam.isOpen();
		if (isOpen != shownOpen && ch != null && ch.isAlive() && (curAnim == closed || curAnim == open)){
			shownOpen = isOpen;
			idle = isOpen ? open : closed;
			run = idle;
			play( idle );
		}
	}

	@Override
	public void zap( int cell ) {
		super.zap( cell );
		MagicMissile.boltFromChar( parent, MagicMissile.LIGHT_MISSILE, this, cell, new Callback() {
			@Override
			public void call() {
				((PearlClam) ch).onZapComplete();
			}
		} );
		Sample.INSTANCE.play( Assets.Sounds.ZAP );
	}

	@Override
	public void onComplete( Animation anim ) {
		if (anim == zap) idle();
		super.onComplete( anim );
	}
}
