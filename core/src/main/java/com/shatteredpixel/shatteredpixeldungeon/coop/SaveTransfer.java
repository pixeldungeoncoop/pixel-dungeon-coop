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
import com.shatteredpixel.shatteredpixeldungeon.Badges;
import com.shatteredpixel.shatteredpixeldungeon.GamesInProgress;
import com.shatteredpixel.shatteredpixeldungeon.Rankings;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.CoopInvite;
import com.shatteredpixel.shatteredpixeldungeon.journal.Journal;
import com.watabou.utils.FileUtils;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Export and import of all save data: the game slots (including the autosave slot), rankings, badges,
 * journal and coop notes. Used to move the saves to another device or to the renamed app
 * (com.cedric.spdkoop → com.ceddie.pixeldungeoncoop), whose data Android keeps apart.
 *
 * The export is one line of text like an invite (prefix + base64url of a zip), so it travels as a file
 * through messengers and arrives through the same ways: opened with the game or chosen in the menu.
 * Settings aren't part of it, they belong to the device.
 */
public class SaveTransfer {

	public static final String PREFIX = "PDCOOPSAVE1.";
	public static final String FILE_PREFIX = "pixel-dungeon-coop-spielstaende";
	public static final String FILE_EXT = ".spdkoop";

	//largest export that is read back (files and zip); saves are usually far smaller
	public static final int MAX_BYTES = 32 * 1024 * 1024;

	//top level entries that are save data: game slots (game1..game6, game100, game100-last), coop notes, *.dat
	private static final Pattern TOP_DIR = Pattern.compile("game\\d{1,3}(-last)?|coop_notes");
	private static final Pattern TOP_FILE = Pattern.compile("[a-z0-9_-]{1,40}\\.dat");
	private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_.-]{1,80}");

	public static boolean isExport( String text ){
		return text != null && text.contains(PREFIX);
	}

	//*************
	//*  Export   *
	//*************

	//the export as text, null if there is nothing to export
	public static String export() throws IOException {
		Map<String, byte[]> files = collect();
		if (files.isEmpty()) return null;
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(bytes)){
			for (Map.Entry<String, byte[]> e : files.entrySet()){
				zip.putNextEntry(new ZipEntry(e.getKey()));
				zip.write(e.getValue());
				zip.closeEntry();
			}
		}
		return PREFIX + CoopInvite.Base64Url.encode(bytes.toByteArray()) + "\n";
	}

	//all save files by their path relative to the save folder
	static Map<String, byte[]> collect(){
		Map<String, byte[]> result = new LinkedHashMap<>();
		FileHandle root = FileUtils.getFileHandle("");
		if (root == null || !root.isDirectory()) return result;
		for (FileHandle f : root.list()){
			if (f.isDirectory() ? TOP_DIR.matcher(f.name()).matches() : TOP_FILE.matcher(f.name()).matches()){
				add(f, f.name(), result);
			}
		}
		return result;
	}

	private static void add( FileHandle f, String path, Map<String, byte[]> result ){
		if (f.isDirectory()){
			for (FileHandle c : f.list()){
				if (NAME.matcher(c.name()).matches()) add(c, path + "/" + c.name(), result);
			}
		} else {
			result.put(path, f.readBytes());
		}
	}

	//*************
	//*  Import   *
	//*************

	/**
	 * The files of an export, null if the text isn't a valid export. Every path is checked: only save data,
	 * nothing outside of the save folder.
	 */
	public static Map<String, byte[]> read( String text ){
		if (!isExport(text)) return null;
		int start = text.indexOf(PREFIX) + PREFIX.length();
		int end = start;
		while (end < text.length() && CoopInvite.Base64Url.isChar(text.charAt(end))) end++;
		byte[] zipped = CoopInvite.Base64Url.decode(text.substring(start, end));
		if (zipped == null || zipped.length == 0) return null;
		Map<String, byte[]> files = new LinkedHashMap<>();
		long total = 0;
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(zipped))){
			ZipEntry e;
			byte[] buf = new byte[8192];
			while ((e = zip.getNextEntry()) != null){
				if (e.isDirectory()) continue;
				if (!validPath(e.getName())) return null;
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				int n;
				while ((n = zip.read(buf)) > 0){
					total += n;
					if (total > MAX_BYTES) return null;
					out.write(buf, 0, n);
				}
				files.put(e.getName(), out.toByteArray());
			}
		} catch (IOException | RuntimeException ex){
			return null;
		}
		return files.isEmpty() ? null : files;
	}

	static boolean validPath( String path ){
		String[] parts = path.split("/", -1);
		if (parts.length == 1) return TOP_FILE.matcher(parts[0]).matches();
		if (!TOP_DIR.matcher(parts[0]).matches()) return false;
		for (int i = 1; i < parts.length; i++){
			if (!NAME.matcher(parts[i]).matches() || parts[i].equals(".") || parts[i].equals("..")) return false;
		}
		return true;
	}

	//how many game slots an export holds (for the question before importing)
	public static int slotCount( Map<String, byte[]> files ){
		ArrayList<String> slots = new ArrayList<>();
		for (String path : files.keySet()){
			int slash = path.indexOf('/');
			if (slash < 0) continue;
			String top = path.substring(0, slash);
			if (top.matches("game\\d{1,3}") && path.endsWith("/game.dat") && !slots.contains(top)) slots.add(top);
		}
		return slots.size();
	}

	/**
	 * Writes the files of an export into the save folder. Game slots of the export replace the slots on
	 * this device completely, other slots stay. Loaded data is dropped, so the game reads the new files.
	 */
	public static void apply( Map<String, byte[]> files ) throws IOException {
		Rankings.INSTANCE.unload();
		Badges.unload();
		Journal.unload();

		//a slot of the export replaces the whole slot here, so no old depth files stay behind
		ArrayList<String> dirs = new ArrayList<>();
		for (String path : files.keySet()){
			int slash = path.indexOf('/');
			if (slash > 0 && !dirs.contains(path.substring(0, slash))) dirs.add(path.substring(0, slash));
		}
		for (String dir : dirs){
			if (FileUtils.dirExists(dir)) FileUtils.deleteDir(dir);
		}

		for (Map.Entry<String, byte[]> e : files.entrySet()){
			FileHandle f = FileUtils.getFileHandle(e.getKey());
			try (OutputStream out = f.write(false)){
				out.write(e.getValue());
			}
		}

		for (int i = 1; i <= GamesInProgress.MAX_SLOTS; i++) GamesInProgress.setUnknown(i);
		GamesInProgress.setUnknown(GamesInProgress.AUTO_SLOT);
		Rankings.INSTANCE.load();
		Badges.loadGlobal();
		Journal.loadGlobal();
	}

	//a file name with the date, so several exports don't overwrite each other
	public static String fileName(){
		java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd-HHmm", java.util.Locale.ROOT);
		return FILE_PREFIX + "-" + f.format(new java.util.Date()) + FILE_EXT;
	}
}
