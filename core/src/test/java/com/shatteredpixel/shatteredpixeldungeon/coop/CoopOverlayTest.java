/*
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

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class CoopOverlayTest {

	@Test
	public void stepsBeforePartner(){
		//equal speed and time: one step, then the partner
		assertEquals(1, CoopOverlay.steps(0f, 1f));
		//partner one turn ahead: after one step both have the same time and the partner goes first
		assertEquals(1, CoopOverlay.steps(1f, 1f));
		assertEquals(2, CoopOverlay.steps(1.5f, 1f));
		assertEquals(2, CoopOverlay.steps(2f, 1f));
		//hasted hero (two steps per turn)
		assertEquals(2, CoopOverlay.steps(1f, 0.5f));
		assertEquals(3, CoopOverlay.steps(1.2f, 0.5f));
		//slowed hero: still the current action
		assertEquals(1, CoopOverlay.steps(1f, 2f));
		//the partner is behind: only the current action
		assertEquals(1, CoopOverlay.steps(-3f, 1f));
	}
}
