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
package com.shatteredpixel.shatteredpixeldungeon.actors.mobs;

import com.shatteredpixel.shatteredpixeldungeon.coop.BalanceParam;
import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Invisibility;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.coop.Party;
import com.shatteredpixel.shatteredpixeldungeon.effects.MagicMissile;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.sprites.BellJellySprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.watabou.noosa.audio.Sample;
import com.watabou.utils.PathFinder;

//floats over everything. Its shock travels through water: it reaches far, and jumps over to a
//partner who stands in the water too. Dry feet are the protection. It dies with a last discharge.
public class BellJelly extends Mob {

	{
		spriteClass = BellJellySprite.class;

		HP = HT = BalanceParam.JELLY_HP.get();
		defenseSkill = BalanceParam.JELLY_DEF.get();
		baseSpeed = BalanceParam.JELLY_SPEED.factor();

		EXP = BalanceParam.JELLY_EXP.get();
		maxLvl = BalanceParam.JELLY_MAX_LVL.get();

		flying = true;

		properties.add( Property.ELECTRIC );
	}

	@Override
	public int damageRoll() {
		return BalanceParam.roll( BalanceParam.JELLY_DMG_MIN, BalanceParam.JELLY_DMG_MAX );
	}

	@Override
	public int attackSkill( Char target ) {
		return BalanceParam.JELLY_ATK.get();
	}

	private boolean canShock( Char enemy ){
		return Dungeon.level.water[enemy.pos]
				&& Dungeon.level.distance( pos, enemy.pos ) <= BalanceParam.JELLY_WATER_RANGE.get()
				&& new Ballistica( pos, enemy.pos, Ballistica.MAGIC_BOLT ).collisionPos == enemy.pos;
	}

	@Override
	protected boolean canAttack( Char enemy ) {
		return super.canAttack( enemy ) || canShock( enemy );
	}

	@Override
	protected boolean doAttack( Char enemy ) {
		if (Dungeon.level.adjacent( pos, enemy.pos ) || !canShock( enemy )){
			return super.doAttack( enemy );
		}
		if (sprite != null && (sprite.visible || enemy.sprite.visible)){
			sprite.zap( enemy.pos );
			return false;
		}
		shock();
		return true;
	}

	public static class Shock {}

	private void shock(){
		spend( 1f );
		Invisibility.dispel( this );
		Char enemy = this.enemy;
		if (hit( this, enemy, true )){
			strike( enemy, BalanceParam.roll( BalanceParam.JELLY_SHOCK_MIN, BalanceParam.JELLY_SHOCK_MAX ) );
			if (enemy.sprite != null) chain( enemy );
		} else {
			enemy.sprite.showStatus( CharSprite.NEUTRAL, enemy.defenseVerb() );
		}
	}

	private void chain( Char from ){
		for (Hero partner : Party.heroes){
			if (partner != from && partner.isAlive() && Dungeon.level.water[partner.pos]
					&& Dungeon.level.distance( from.pos, partner.pos ) <= BalanceParam.JELLY_CHAIN_RANGE.get()){
				MagicMissile.boltFromChar( from.sprite.parent, MagicMissile.ELMO, from.sprite, partner.pos, () -> {} );
				Sample.INSTANCE.play( Assets.Sounds.LIGHTNING );
				GLog.w( Messages.get( this, "chain" ) );
				strike( partner, BalanceParam.roll( BalanceParam.JELLY_CHAIN_MIN, BalanceParam.JELLY_CHAIN_MAX ) );
			}
		}
	}

	private void strike( Char target, int damage ){
		target.damage( damage, new Shock() );
		if (!target.isAlive() && target instanceof Hero){
			Dungeon.fail( this );
			GLog.n( Messages.get( this, "shock_kill" ) );
		}
	}

	public void onZapComplete(){
		shock();
		next();
	}

	@Override
	public void die( Object cause ) {
		super.die( cause );
		boolean visible = Dungeon.level.heroFOV[pos];
		for (int offset : PathFinder.NEIGHBOURS8){
			Char ch = com.shatteredpixel.shatteredpixeldungeon.actors.Actor.findChar( pos + offset );
			if (ch != null && ch.isAlive() && ch.alignment != alignment){
				strike( ch, BalanceParam.roll( BalanceParam.JELLY_DEATH_MIN, BalanceParam.JELLY_DEATH_MAX ) );
			}
		}
		if (visible) Sample.INSTANCE.play( Assets.Sounds.LIGHTNING );
	}
}
