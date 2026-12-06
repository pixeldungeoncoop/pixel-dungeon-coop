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
package com.shatteredpixel.shatteredpixeldungeon.ui;

import com.shatteredpixel.shatteredpixeldungeon.Chrome;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.coop.CoopUI;
import com.shatteredpixel.shatteredpixeldungeon.coop.Party;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.HeroSprite;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndHero;
import com.watabou.noosa.BitmapText;
import com.watabou.noosa.Camera;
import com.watabou.noosa.ColorBlock;
import com.watabou.noosa.Image;
import com.watabou.noosa.NinePatch;
import com.watabou.noosa.ui.Component;

/**
 * Compact display of the partner hero in coop: portrait with level, HP and experience bars, buffs.
 * Clicking it shows the partner's details.
 */
public class PartnerPane extends Component {

	public static final int HEIGHT = 18;
	public static final int WIDTH = 82;

	private NinePatch bg;
	private Image avatar;
	private ColorBlock hpBg;
	private ColorBlock hp;
	private ColorBlock shield;
	private ColorBlock expBg;
	private ColorBlock exp;
	private BitmapText name;
	private BitmapText level;
	private BuffIndicator buffs;
	private Button info;

	private Hero shown;
	private int lastTier = -1;
	private int lastLvl = -1;

	@Override
	protected void createChildren() {
		super.createChildren();

		bg = Chrome.get( Chrome.Type.TOAST_TR );
		add( bg );

		hpBg = new ColorBlock( 1, 1, 0xFF330000 );
		add( hpBg );
		shield = new ColorBlock( 1, 1, 0xFFBBBBBB );
		add( shield );
		hp = new ColorBlock( 1, 1, 0xFFCC0000 );
		add( hp );

		//the yellow of the experience bar in the status pane
		expBg = new ColorBlock( 1, 1, 0xFF332E00 );
		add( expBg );
		exp = new ColorBlock( 1, 1, 0xFFFFDD44 );
		add( exp );

		name = new BitmapText( PixelScene.pixelFont );
		add( name );

		info = new Button(){
			@Override
			protected void onClick() {
				if (shown != null) {
					if (shown.sprite != null){
						Camera.main.panTo( shown.sprite.center(), 5f );
						//looking at the partner: the own hero's next step doesn't take the camera back
						Camera.main.userMoved = true;
					}
					GameScene.show( new WndHero( shown ) );
				}
			}
		};
		add( info );

		level = new BitmapText( PixelScene.pixelFont );
		level.hardlight( 0xFFFFAA );
		add( level );

		width = WIDTH;
		height = HEIGHT;
	}

	private void setHero( Hero hero ){
		shown = hero;
		if (avatar != null) avatar.killAndErase();
		avatar = HeroSprite.avatar( hero );
		avatar.scale.set( 0.75f );
		add( avatar );
		lastTier = hero.tier();
		//in front of the new avatar
		remove( level );
		add( level );
		lastLvl = -1;

		if (buffs == null) {
			buffs = new BuffIndicator( hero, false );
			add( buffs );
		} else {
			buffs.setTarget( hero );
		}

		name.text( CoopUI.shortName( hero ) );
		name.hardlight( CoopUI.color( hero ) );
		name.measure();
		layout();
	}

	@Override
	protected void layout() {
		super.layout();

		bg.x = x;
		bg.y = y;
		bg.size( width, height );

		if (avatar != null) {
			avatar.x = x + 2;
			avatar.y = y + (height - avatar.height()) / 2f;
			PixelScene.align( avatar );
		}

		name.x = x + 13;
		name.y = y + 2;
		PixelScene.align( name );

		hpBg.x = hp.x = shield.x = name.x + name.width() + 2;
		hpBg.y = hp.y = shield.y = y + 3;
		hpBg.size( x + width - 3 - hpBg.x, 3 );

		expBg.x = exp.x = hpBg.x;
		expBg.y = exp.y = hpBg.y + 4;
		expBg.size( hpBg.width(), 1 );

		placeLevel();

		if (buffs != null) {
			buffs.setRect( x + 13, y + 8, width - 15, 8 );
		}

		info.setRect( x, y, width, height );
	}

	//bottom right corner of the portrait
	private void placeLevel(){
		level.x = x + 13 - level.width();
		level.y = y + height - level.height() - 1;
		PixelScene.align( level );
	}

	@Override
	public synchronized void update() {
		super.update();

		Hero partner = Party.partnerOf( Party.local() );
		visible = active = partner != null;
		if (partner == null) return;

		if (partner != shown){
			setHero( partner );
		} else if (partner.tier() != lastTier){
			setHero( partner );
		}

		float max = Math.max( 1, partner.HT );
		float hpPercent = Math.max( 0, partner.HP ) / max;
		float shieldPercent = partner.shielding() / max;
		if (hpPercent + shieldPercent > 1){
			float excess = hpPercent + shieldPercent;
			hpPercent /= excess;
			shieldPercent /= excess;
		}
		float barWidth = hpBg.width();
		hp.size( barWidth * hpPercent, 3 );
		shield.size( barWidth * (hpPercent + shieldPercent), 3 );

		exp.size( expBg.width() * Math.min( 1f, partner.exp / (float) Math.max( 1, partner.maxExp() ) ), 1 );
		if (partner.lvl != lastLvl){
			lastLvl = partner.lvl;
			level.text( Integer.toString( lastLvl ) );
			level.measure();
			placeLevel();
		}

		if (partner.isDowned()){
			avatar.tint( 0x000000, 0.6f );
		} else {
			avatar.resetColor();
		}
	}
}
