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

import com.shatteredpixel.shatteredpixeldungeon.ui.Button;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.watabou.gltextures.SmartTexture;
import com.watabou.gltextures.TextureCache;
import com.watabou.noosa.BitmapText;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Gizmo;
import com.watabou.noosa.Group;
import com.watabou.noosa.Image;
import com.watabou.noosa.NinePatch;
import com.watabou.noosa.RenderedText;
import com.watabou.noosa.Visual;
import com.watabou.utils.Bundle;
import com.watabou.utils.RectF;

import java.util.ArrayList;

/**
 * Turns a window into a list of simple drawing instructions (texts, images, frames) and buttons,
 * so that the other device can draw an identical copy and send back clicks (online coop, 4.2).
 *
 * This works for every window without knowing its class, the window logic only runs on the host.
 */
public class WindowCodec {

	public static final String WIDTH    = "w";
	public static final String HEIGHT   = "h";
	public static final String VISUALS  = "v";
	public static final String BUTTONS  = "b";

	public static final String KIND = "k";

	public static class Result {
		public Bundle bundle;
		public ArrayList<Button> buttons = new ArrayList<>();
	}

	public static Result encode( Window wnd ){
		Result r = new Result();
		ArrayList<Bundle> visuals = new ArrayList<>();
		ArrayList<Bundle> buttons = new ArrayList<>();
		walk( wnd, wnd, wnd.camera, visuals, buttons, r.buttons );

		r.bundle = new Bundle();
		r.bundle.put( WIDTH, wnd.windowWidth() );
		r.bundle.put( HEIGHT, wnd.windowHeight() );
		r.bundle.put( VISUALS, visuals.toArray(new Bundle[0]) );
		r.bundle.put( BUTTONS, buttons.toArray(new Bundle[0]) );
		return r;
	}

	//converts a point in a gizmo's camera to the window's coordinates
	private static float[] toWindow( Camera wndCam, Camera cam, float x, float y ){
		if (cam == null || cam == wndCam) return new float[]{x, y};
		float sx = (x - cam.scroll.x) * cam.zoom + cam.x;
		float sy = (y - cam.scroll.y) * cam.zoom + cam.y;
		return new float[]{ (sx - wndCam.x) / wndCam.zoom + wndCam.scroll.x,
				(sy - wndCam.y) / wndCam.zoom + wndCam.scroll.y };
	}

	//true if a rectangle in a camera is at least partly visible in it, e.g. inside a scroll pane
	private static boolean inCamera( Camera cam, Camera wndCam, float x, float y, float w, float h ){
		if (cam == null || cam == wndCam) return true;
		return x + w > cam.scroll.x && y + h > cam.scroll.y
				&& x < cam.scroll.x + cam.width && y < cam.scroll.y + cam.height;
	}

	private static void walk( Window wnd, Group group, Camera cam, ArrayList<Bundle> visuals,
							  ArrayList<Bundle> buttons, ArrayList<Button> buttonObjects ){
		for (Gizmo g : group.membersCopy()){
			if (g == null || !g.exists || !g.visible || wnd.isFramePart(g)) continue;
			Camera c = g.camera != null ? g.camera : cam;

			if (g instanceof Button && g.active){
				Button b = (Button) g;
				if (inCamera(c, wnd.camera, b.left(), b.top(), b.width(), b.height())) {
					float[] p = toWindow(wnd.camera, c, b.left(), b.top());
					Bundle bb = new Bundle();
					bb.put("x", p[0]);
					bb.put("y", p[1]);
					bb.put("w", b.width());
					bb.put("h", b.height());
					buttons.add(bb);
					buttonObjects.add(b);
				}
			}

			if (g instanceof Group){
				walk( wnd, (Group) g, c, visuals, buttons, buttonObjects );
			} else if (g instanceof Visual){
				Bundle v = encodeVisual( (Visual) g );
				if (v != null){
					Visual vis = (Visual) g;
					if (!inCamera(c, wnd.camera, vis.x, vis.y, vis.width(), vis.height())) continue;
					float[] p = toWindow(wnd.camera, c, vis.x, vis.y);
					v.put("x", p[0]);
					v.put("y", p[1]);
					visuals.add(v);
				}
			}
		}
	}

	private static Bundle encodeVisual( Visual v ){
		Bundle b = new Bundle();
		if (v instanceof RenderedText){
			RenderedText t = (RenderedText) v;
			if (t.text() == null || t.text().isEmpty()) return null;
			b.put(KIND, "t");
			b.put("s", t.text());
			b.put("z", t.size());
		} else if (v instanceof Image){
			Image i = (Image) v;
			String key = textureKey(i.texture);
			if (key == null) return null;
			b.put(KIND, "i");
			b.put("tx", key);
			RectF f = i.frame();
			b.put("uv", new float[]{f.left, f.top, f.right, f.bottom});
			b.put("fh", i.flipHorizontal);
			b.put("fv", i.flipVertical);
		} else if (v instanceof NinePatch){
			NinePatch n = (NinePatch) v;
			String key = textureKey(n.texture);
			if (key == null) return null;
			b.put(KIND, "n");
			b.put("tx", key);
			RectF f = n.outerUV();
			b.put("px", new int[]{ Math.round(f.left * n.texture.width), Math.round(f.top * n.texture.height),
					Math.round(f.width() * n.texture.width), Math.round(f.height() * n.texture.height)});
			b.put("m", new int[]{n.marginLeft(), n.marginTop(), n.marginRight(), n.marginBottom()});
			b.put("sw", n.width);
			b.put("sh", n.height);
			b.put("fh", n.flippedHorizontal());
			b.put("fv", n.flippedVertical());
		} else if (v instanceof BitmapText){
			BitmapText t = (BitmapText) v;
			if (t.text() == null || t.text().isEmpty()) return null;
			b.put(KIND, "b");
			b.put("s", t.text());
		} else {
			return null;
		}
		b.put("sc", new float[]{v.scale.x, v.scale.y, v.origin.x, v.origin.y, v.angle});
		b.put("c", new float[]{v.rm, v.gm, v.bm, v.am, v.ra, v.ga, v.ba, v.aa});
		return b;
	}

	//only textures which the other device can load itself are sent
	private static String textureKey( SmartTexture texture ){
		if (texture == null) return null;
		Object key = TextureCache.keyOf(texture);
		if (!(key instanceof String)) return null;
		String s = (String) key;
		if (s.startsWith("1x1:")) return s;
		if (s.endsWith(".png")) return s;
		return null;
	}

	//creates a copy of an encoded visual, null if it can't be drawn here
	public static Visual decodeVisual( Bundle b, BitmapText.Font pixelFont ){
		Visual v;
		switch (b.getString(KIND)){
			case "t":
				v = new RenderedText(b.getString("s"), b.getInt("z"));
				break;
			case "i":
				Image img = new Image(texture(b.getString("tx")));
				float[] uv = b.getFloatArray("uv");
				img.frame(new RectF(uv[0], uv[1], uv[2], uv[3]));
				img.flipHorizontal = b.getBoolean("fh");
				img.flipVertical = b.getBoolean("fv");
				v = img;
				break;
			case "n":
				int[] px = b.getIntArray("px");
				int[] m = b.getIntArray("m");
				NinePatch n = new NinePatch(texture(b.getString("tx")), px[0], px[1], px[2], px[3], m[0], m[1], m[2], m[3]);
				n.size(b.getFloat("sw"), b.getFloat("sh"));
				n.flipHorizontal(b.getBoolean("fh"));
				n.flipVertical(b.getBoolean("fv"));
				v = n;
				break;
			case "b":
				BitmapText t = new BitmapText(b.getString("s"), pixelFont);
				t.measure();
				v = t;
				break;
			default:
				return null;
		}
		float[] sc = b.getFloatArray("sc");
		if (sc != null && sc.length == 5){
			v.scale.set(sc[0], sc[1]);
			v.origin.set(sc[2], sc[3]);
			v.angle = sc[4];
		}
		float[] c = b.getFloatArray("c");
		if (c != null && c.length == 8){
			v.rm = c[0]; v.gm = c[1]; v.bm = c[2]; v.am = c[3];
			v.ra = c[4]; v.ga = c[5]; v.ba = c[6]; v.aa = c[7];
		}
		v.x = b.getFloat("x");
		v.y = b.getFloat("y");
		return v;
	}

	private static Object texture( String key ){
		if (key.startsWith("1x1:")){
			try {
				return TextureCache.createSolid(Integer.parseInt(key.substring(4)));
			} catch (NumberFormatException e){
				return TextureCache.createSolid(0xFFFFFFFF);
			}
		}
		return key;
	}
}
