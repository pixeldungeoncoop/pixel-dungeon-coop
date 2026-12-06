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

package com.shatteredpixel.shatteredpixeldungeon.android;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/**
 * Hands the files of online coop invites to other apps (e.g. a messenger), read only.
 * The files live in the cache folder, other apps only get access to the one file they were given.
 */
public class InviteProvider extends ContentProvider {

	public static final String MIME_TYPE = "application/octet-stream";

	public static File folder( Context context ){
		File dir = new File( context.getCacheDir(), "share" );
		if (!dir.exists()) dir.mkdirs();
		return dir;
	}

	public static Uri uriFor( Context context, String fileName ){
		return Uri.parse( "content://" + context.getPackageName() + ".invite/" + Uri.encode( fileName ) );
	}

	//the file of an uri, only inside of the share folder
	private File fileFor( Uri uri ) throws FileNotFoundException {
		String name = uri.getLastPathSegment();
		if (name == null || getContext() == null) throw new FileNotFoundException();
		try {
			File dir = folder( getContext() ).getCanonicalFile();
			File f = new File( dir, name ).getCanonicalFile();
			if (!dir.equals( f.getParentFile() ) || !f.exists()) throw new FileNotFoundException();
			return f;
		} catch (IOException e) {
			throw new FileNotFoundException();
		}
	}

	@Override
	public boolean onCreate() {
		return true;
	}

	@Override
	public String getType( Uri uri ) {
		return MIME_TYPE;
	}

	@Override
	public ParcelFileDescriptor openFile( Uri uri, String mode ) throws FileNotFoundException {
		if (!"r".equals( mode )) throw new FileNotFoundException( "read only" );
		return ParcelFileDescriptor.open( fileFor( uri ), ParcelFileDescriptor.MODE_READ_ONLY );
	}

	//messengers ask for the name and size of the file
	@Override
	public Cursor query( Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder ) {
		File f;
		try {
			f = fileFor( uri );
		} catch (FileNotFoundException e) {
			return null;
		}
		if (projection == null) projection = new String[]{ OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE };
		MatrixCursor cursor = new MatrixCursor( projection, 1 );
		Object[] row = new Object[projection.length];
		for (int i = 0; i < projection.length; i++){
			if (OpenableColumns.DISPLAY_NAME.equals( projection[i] )) row[i] = f.getName();
			else if (OpenableColumns.SIZE.equals( projection[i] )) row[i] = f.length();
		}
		cursor.addRow( row );
		return cursor;
	}

	@Override
	public Uri insert( Uri uri, ContentValues values ) {
		throw new UnsupportedOperationException();
	}

	@Override
	public int delete( Uri uri, String selection, String[] selectionArgs ) {
		throw new UnsupportedOperationException();
	}

	@Override
	public int update( Uri uri, ContentValues values, String selection, String[] selectionArgs ) {
		throw new UnsupportedOperationException();
	}
}
