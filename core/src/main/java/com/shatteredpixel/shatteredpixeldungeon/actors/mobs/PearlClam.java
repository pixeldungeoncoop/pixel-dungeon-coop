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
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.actors.buffs.Invisibility;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.items.Gold;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.levels.TideLevel;
import com.shatteredpixel.shatteredpixeldungeon.mechanics.Ballistica;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.PearlClamSprite;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;

//never moves. At ebb it is shut and can't be hurt. When the water comes it opens and spits
//pearls across the room, which is also the only time it can be killed: the fight happens at high tide.
public class PearlClam extends Mob {

	{
		spriteClass = PearlClamSprite.class;

		HP = HT = BalanceParam.CLAM_HP.get();
		defenseSkill = BalanceParam.CLAM_DEF.get();

		EXP = BalanceParam.CLAM_EXP.get();
		maxLvl = BalanceParam.CLAM_MAX_LVL.get();

		lootChance = 1f;

		state = WANDERING;

		properties.add( Property.IMMOVABLE );
	}

	public static boolean isOpen(){
		return TideLevel.stage() >= BalanceParam.CLAM_OPEN_STAGE.get();
	}

	@Override
	public boolean isInvulnerable( Class effect ) {
		return !isOpen() || super.isInvulnerable( effect );
	}

	@Override
	protected boolean getCloser( int target ) {
		return false;
	}

	@Override
	protected boolean getFurther( int target ) {
		return false;
	}

	@Override
	public Item createLoot() {
		return new Gold( BalanceParam.roll( BalanceParam.CLAM_GOLD_MIN, BalanceParam.CLAM_GOLD_MAX ) );
	}

	@Override
	public int damageRoll() {
		return BalanceParam.roll( BalanceParam.CLAM_DMG_MIN, BalanceParam.CLAM_DMG_MAX );
	}

	@Override
	public int attackSkill( Char target ) {
		return BalanceParam.CLAM_ATK.get();
	}

	@Override
	public int drRoll() {
		return super.drRoll() + BalanceParam.roll( BalanceParam.CLAM_DR_MIN, BalanceParam.CLAM_DR_MAX );
	}

	@Override
	protected boolean canAttack( Char enemy ) {
		return isOpen() && new Ballistica( pos, enemy.pos, Ballistica.MAGIC_BOLT ).collisionPos == enemy.pos;
	}

	@Override
	protected boolean doAttack( Char enemy ) {
		if (sprite != null && (sprite.visible || enemy.sprite.visible)){
			sprite.zap( enemy.pos );
			return false;
		}
		spit();
		return true;
	}

	public static class Pearl {}

	private void spit(){
		//a new pearl takes its time
		spend( BalanceParam.CLAM_RELOAD.get() );
		Invisibility.dispel( this );
		Char enemy = this.enemy;
		if (hit( this, enemy, true )){
			enemy.damage( damageRoll(), new Pearl() );
			if (!enemy.isAlive() && enemy instanceof Hero){
				Dungeon.fail( this );
				GLog.n( Messages.get( this, "pearl_kill" ) );
			}
		} else {
			enemy.sprite.showStatus( CharSprite.NEUTRAL, enemy.defenseVerb() );
		}
	}

	public void onZapComplete(){
		spit();
		next();
	}
}
