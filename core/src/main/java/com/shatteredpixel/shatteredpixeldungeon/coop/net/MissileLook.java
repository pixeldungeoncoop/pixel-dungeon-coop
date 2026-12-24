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
package com.shatteredpixel.shatteredpixeldungeon.coop.net;

import com.shatteredpixel.shatteredpixeldungeon.effects.particles.LeafParticle;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.watabou.noosa.particles.Emitter;
import com.watabou.utils.Bundle;
import com.watabou.utils.Reflection;

import java.lang.reflect.Modifier;

/**
 * Stands for something in the air which can't be restored on the other device: the arrows of the spirit bow and the
 * shots of scorpios only exist as a part of their bow or enemy. Without it they were shown as a spinning blank item.
 */
public class MissileLook extends Item {

	private static final String KIND = "kind", PICTURE = "picture", GLOW = "glow", PERIOD = "period", LEAVES = "leaves";

	//what it stands for, MissileSprite gives it the same flight
	public Class<?> kind;

	private ItemSprite.Glowing glow;
	private boolean leaves;

	/** the item itself, or its look if the other device couldn't restore it */
	static Item of( Item item ){
		Class<?> cls = item.getClass();
		if (cls.getEnclosingClass() == null || Modifier.isStatic( cls.getModifiers() )) return item;
		MissileLook look = new MissileLook();
		look.kind = cls;
		look.image = item.image();
		look.glow = item.glowing();
		look.leaves = item.emitter() != null;
		return look;
	}

	@Override
	public ItemSprite.Glowing glowing() {
		return glow;
	}

	@Override
	public Emitter emitter() {
		if (!leaves) return null;
		Emitter e = new Emitter();
		e.pos( 5, 5 );
		e.fillTarget = false;
		e.pour( LeafParticle.GENERAL, 0.01f );
		return e;
	}

	@Override
	public void storeInBundle( Bundle bundle ) {
		super.storeInBundle( bundle );
		bundle.put( KIND, kind.getName() );
		bundle.put( PICTURE, image );
		if (glow != null){
			bundle.put( GLOW, glow.color );
			bundle.put( PERIOD, glow.period );
		}
		bundle.put( LEAVES, leaves );
	}

	@Override
	public void restoreFromBundle( Bundle bundle ) {
		super.restoreFromBundle( bundle );
		kind = Reflection.forName( bundle.getString( KIND ) );
		image = bundle.getInt( PICTURE );
		if (bundle.contains( GLOW )) glow = new ItemSprite.Glowing( bundle.getInt( GLOW ), bundle.getFloat( PERIOD ) );
		leaves = bundle.getBoolean( LEAVES );
	}
}
