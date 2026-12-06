/*
 * SPD Koop
 * Copyright (C) 2026 ceddie
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.shatteredpixel.shatteredpixeldungeon.coop;

import com.shatteredpixel.shatteredpixeldungeon.coop.net.CoopInvite;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class SaveTransferTest {

	private static String export( String... namesAndContents ) throws Exception {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(bytes)){
			for (int i = 0; i < namesAndContents.length; i += 2){
				zip.putNextEntry(new ZipEntry(namesAndContents[i]));
				zip.write(namesAndContents[i+1].getBytes("UTF-8"));
				zip.closeEntry();
			}
		}
		return "some message text\n" + SaveTransfer.PREFIX + CoopInvite.Base64Url.encode(bytes.toByteArray()) + "\n";
	}

	@Test
	public void readsSaveData() throws Exception {
		String text = export("game1/game.dat", "a", "game1/depth3.dat", "b", "game100/game.dat", "c",
				"game100-last/game.dat", "d", "badges.dat", "e", "coop_notes/123.dat", "f");
		assertTrue(SaveTransfer.isExport(text));
		Map<String, byte[]> files = SaveTransfer.read(text);
		assertNotNull(files);
		assertEquals(6, files.size());
		assertArrayEquals("b".getBytes("UTF-8"), files.get("game1/depth3.dat"));
		//game1 and game100 (autosave), not the backup game100-last
		assertEquals(2, SaveTransfer.slotCount(files));
	}

	//a prepared file must not write anywhere but into the save data
	@Test
	public void rejectsForeignPaths() throws Exception {
		for (String bad : new String[]{"../evil.dat", "game1/../../evil.dat", "/etc/passwd", "settings.xml",
				"files/game.dat", "game1/sub/../x", "game1\\..\\x.dat", "game1/.", "badges.dat/x", "GAME1/game.dat"}){
			assertNull(bad, SaveTransfer.read(export(bad, "x")));
			assertFalse(bad, SaveTransfer.validPath(bad));
		}
		assertNull(SaveTransfer.read("no export here"));
		assertNull(SaveTransfer.read(SaveTransfer.PREFIX + "%%%"));
		assertNull(SaveTransfer.read(SaveTransfer.PREFIX + CoopInvite.Base64Url.encode(new byte[]{1, 2, 3})));
	}
}
