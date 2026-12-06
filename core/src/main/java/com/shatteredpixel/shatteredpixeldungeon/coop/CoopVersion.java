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

import com.watabou.noosa.Game;

/**
 * Coop: the fork has its own version number. The version name (build.gradle appVersionName) is
 * "COOP_VERSION-spdSPD_VERSION", e.g. "0.1.0-spd4.0.3", debug builds add "-INDEV" (which switches
 * the debug features on, see DeviceCompat.isDebug()). Reports keep the raw name, the menus show it
 * as "COOP v0.1.0 based on SPD v4.0.3".
 */
public class CoopVersion {

	private static final String SPD_MARK = "-spd";

	private static String raw(){
		return Game.version == null ? "" : Game.version.replace( "-INDEV", "" );
	}

	//the fork's own version, e.g. "0.1.0"
	public static String coop(){
		String v = raw();
		int i = v.indexOf( SPD_MARK );
		return i < 0 ? v : v.substring( 0, i );
	}

	//the Shattered Pixel Dungeon version the fork is based on, e.g. "4.0.3", or null if unknown
	public static String spd(){
		String v = raw();
		int i = v.indexOf( SPD_MARK );
		return i < 0 ? null : v.substring( i + SPD_MARK.length() );
	}

	//"COOP v0.1.0 based on SPD v4.0.3", for the title screen
	public static String full(){
		String spd = spd();
		return spd == null ? "COOP v" + coop() : "COOP v" + coop() + " based on SPD v" + spd;
	}

	//"COOP v0.1.0", where there is little room (in-game menu)
	public static String brief(){
		return "COOP v" + coop();
	}
}
