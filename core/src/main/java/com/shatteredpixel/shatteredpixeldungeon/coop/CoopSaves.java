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

import com.badlogic.gdx.files.FileHandle;
import com.shatteredpixel.shatteredpixeldungeon.GamesInProgress;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.watabou.utils.FileUtils;

/**
 * Coop: the last save of a run which ended in a game over is kept, so the players can load it from the
 * game over screen instead of starting over. The game files are copied aside before the game deletes them.
 * Also copies a running game into another slot (WndSaveSlot).
 */
public class CoopSaves {

	private static String backupFolder( int slot ){
		return GamesInProgress.gameFolder( slot ) + "-last";
	}

	//actor thread, right before the run's files are deleted (Hero.reallyDie)
	public static void backup( int slot ){
		try {
			FileUtils.deleteDir( backupFolder( slot ) );
			if (!GamesInProgress.gameExists( slot )) return;
			copyFiles( GamesInProgress.gameFolder( slot ), backupFolder( slot ) );
		} catch (Exception e){
			ShatteredPixelDungeon.reportException( e );
		}
	}

	public static boolean hasBackup( int slot ){
		return FileUtils.fileExists( backupFolder( slot ) + "/" + gameFileName() );
	}

	//puts the kept files back in place of the deleted run, which can then be continued as usual
	public static boolean restore( int slot ){
		try {
			for (String file : FileUtils.filesInDir( GamesInProgress.gameFolder( slot ) )){
				FileUtils.deleteFile( GamesInProgress.gameFolder( slot ) + "/" + file );
			}
			copyFiles( backupFolder( slot ), GamesInProgress.gameFolder( slot ) );
			GamesInProgress.setUnknown( slot );
			return GamesInProgress.gameExists( slot );
		} catch (Exception e){
			ShatteredPixelDungeon.reportException( e );
			return false;
		}
	}

	//a copy of the game in another slot, made from the save menu: it is not touched by the run going on
	public static boolean copySlot( int from, int to ){
		try {
			for (String file : FileUtils.filesInDir( GamesInProgress.gameFolder( to ) )){
				FileUtils.deleteFile( GamesInProgress.gameFolder( to ) + "/" + file );
			}
			copyFiles( GamesInProgress.gameFolder( from ), GamesInProgress.gameFolder( to ) );
			GamesInProgress.setUnknown( to );
			return GamesInProgress.gameExists( to );
		} catch (Exception e){
			ShatteredPixelDungeon.reportException( e );
			return false;
		}
	}

	private static String gameFileName(){
		String path = GamesInProgress.gameFile( 0 );
		return path.substring( path.lastIndexOf( '/' ) + 1 );
	}

	private static void copyFiles( String from, String to ){
		FileHandle dst = FileUtils.getFileHandle( to );
		dst.mkdirs();
		for (String file : FileUtils.filesInDir( from )){
			FileUtils.getFileHandle( from + "/" + file ).copyTo( dst.child( file ) );
		}
	}
}
