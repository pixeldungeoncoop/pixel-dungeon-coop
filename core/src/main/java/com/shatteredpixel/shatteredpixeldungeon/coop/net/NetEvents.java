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

import com.shatteredpixel.shatteredpixeldungeon.effects.particles.WoolParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.WindParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.WebParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.SpectralWallParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.SparkParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.SnowParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.SmokeParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.ShaftParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.ShadowParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.SacrificialParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.RainbowParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.PurpleParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.PoisonParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.PitfallParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.LeafParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.FlowParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.FlameParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.EnergyParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.ElmoParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.EarthParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.CorrosionParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.ChallengeParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.BloodParticle;
import com.shatteredpixel.shatteredpixeldungeon.effects.particles.BlastParticle;
import com.watabou.noosa.particles.Emitter;
import com.watabou.noosa.Visual;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.effects.Wound;
import com.shatteredpixel.shatteredpixeldungeon.effects.Surprise;
import com.shatteredpixel.shatteredpixeldungeon.effects.Splash;
import com.shatteredpixel.shatteredpixeldungeon.effects.Speck;
import com.shatteredpixel.shatteredpixeldungeon.effects.Lightning;
import com.shatteredpixel.shatteredpixeldungeon.effects.Flare;
import com.shatteredpixel.shatteredpixeldungeon.effects.Enchanting;
import com.shatteredpixel.shatteredpixeldungeon.effects.Beam;
import com.shatteredpixel.shatteredpixeldungeon.effects.SpellSprite;
import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.Char;
import com.shatteredpixel.shatteredpixeldungeon.effects.MagicMissile;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.MissileSprite;
import com.watabou.noosa.Group;
import com.watabou.noosa.audio.Sample;
import com.watabou.utils.Bundle;
import com.watabou.utils.PointF;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;

/**
 * Lightweight events which let the client play the host's animations and sounds (4.4, step 2).
 * They are only for display and go over the unreliable channel, the next state is always the truth.
 */
public class NetEvents {

	private static final String EVENT = "ev";
	private static final String KIND  = "e";

	//set while playing something the other device shows by itself
	public static boolean muted = false;

	private static boolean sending(){
		return !muted && Net.isHost() && NetHost.clientWelcomed && NetHost.inGame();
	}

	private static Bundle event( String kind ){
		Bundle b = NetSession.message(EVENT);
		b.put(KIND, kind);
		//the state the event follows, the client ignores events of states it has already replaced
		b.put("s", StateSync.lastSentSeq());
		return b;
	}

	//hooked into the sound player once, forwards game sounds of the host
	// --- visual effects (07.11.2026): every kind of effect which the game logic starts goes to the client too

	//particle factories by name, the same on both devices; factories made on the fly (e.g. inline) aren't known
	private static final Class<?>[] PARTICLE_CLASSES = {
			BlastParticle.class,
			BloodParticle.class,
			ChallengeParticle.class,
			CorrosionParticle.class,
			EarthParticle.class,
			ElmoParticle.class,
			EnergyParticle.class,
			FlameParticle.class,
			FlowParticle.class,
			LeafParticle.class,
			PitfallParticle.class,
			PoisonParticle.class,
			PurpleParticle.class,
			RainbowParticle.class,
			SacrificialParticle.class,
			ShadowParticle.class,
			ShaftParticle.class,
			SmokeParticle.class,
			SnowParticle.class,
			SparkParticle.class,
			SpectralWallParticle.class,
			WebParticle.class,
			WindParticle.class,
			WoolParticle.class,
			MagicMissile.MagicParticle.class, MagicMissile.EarthParticle.class, MagicMissile.ShamanParticle.class,
			MagicMissile.WhiteParticle.class, MagicMissile.SlowParticle.class, MagicMissile.ForceParticle.class, MagicMissile.WardParticle.class
	};
	private static IdentityHashMap<Emitter.Factory, String> factoryNames;
	private static HashMap<String, Emitter.Factory> factoriesByName;

	private static synchronized void registerFactories(){
		if (factoryNames != null) return;
		factoryNames = new IdentityHashMap<>();
		factoriesByName = new HashMap<>();
		for (int type = 0; type < 200; type++){
			Emitter.Factory f = Speck.factory( type );
			if (!factoryNames.containsKey( f )){
				factoryNames.put( f, "s" + type );
				factoriesByName.put( "s" + type, f );
			}
		}
		for (Class<?> c : PARTICLE_CLASSES){
			for (Field field : c.getFields()){
				if (!Modifier.isStatic( field.getModifiers() ) || !Emitter.Factory.class.isAssignableFrom( field.getType() )) continue;
				try {
					Emitter.Factory f = (Emitter.Factory) field.get( null );
					String name = c.getSimpleName() + "." + field.getName();
					if (f != null && !factoryNames.containsKey( f )){
						factoryNames.put( f, name );
						factoriesByName.put( name, f );
					}
				} catch (Exception e){
					//not readable, the effect stays on the host
				}
			}
		}
	}

	private static void emitted( Emitter e, Emitter.Factory f, float interval, int quantity, float delay ){
		if (!sending()) return;
		registerFactories();
		Bundle b;
		float[] splash = Splash.describe( f );
		String name = factoryNames.get( f );
		if (splash != null){
			b = event("emit");
			b.put("splash", splash);
		} else if (name != null){
			b = event("emit");
			b.put("f", name);
		} else {
			return;
		}
		Visual target = e.target();
		if (target instanceof CharSprite && ((CharSprite) target).ch != null){
			b.put("id", ((CharSprite) target).ch.id());
		} else if (target != null){
			//something else to follow (e.g. an item): its place now
			b.put("r", new float[]{ target.x, target.y, target.width(), target.height() });
		}
		b.put("p", new float[]{ e.x, e.y, e.width, e.height, interval, delay });
		b.put("q", quantity);
		b.put("fill", e.fillTarget);
		NetSession.sendEvent(b);
	}

	public static void beam( String kind, PointF from, PointF to ){
		if (!sending()) return;
		Bundle b = event("beam");
		b.put("k", kind);
		b.put("p", new float[]{ from.x, from.y, to.x, to.y });
		NetSession.sendEvent(b);
	}

	public static void lightning( List<Lightning.Arc> arcs ){
		if (!sending() || arcs == null) return;
		float[] p = new float[arcs.size() * 4];
		for (int i = 0; i < arcs.size(); i++){
			Lightning.Arc a = arcs.get(i);
			p[4*i] = a.start.x; p[4*i+1] = a.start.y; p[4*i+2] = a.end.x; p[4*i+3] = a.end.y;
		}
		Bundle b = event("light");
		b.put("p", p);
		NetSession.sendEvent(b);
	}

	public static void flare( Flare f, Char on, PointF at, float duration ){
		if (!sending()) return;
		Bundle b = event("flare");
		b.put("n", f.rays);
		b.put("r", f.radius);
		b.put("c", new float[]{ f.rm, f.gm, f.bm, duration });
		b.put("lm", f.lightMode());
		if (on != null) b.put("id", on.id());
		if (at != null) b.put("at", new float[]{ at.x, at.y });
		NetSession.sendEvent(b);
	}

	//marks over a character: a wound, a surprise attack
	public static void mark( String kind, Char ch, float angle ){
		if (!sending() || ch == null) return;
		Bundle b = event("mark");
		b.put("k", kind);
		b.put("id", ch.id());
		b.put("a", angle);
		NetSession.sendEvent(b);
	}

	public static void enchanting( Char ch, Item item ){
		if (!sending() || ch == null || item == null) return;
		Bundle b = event("ench");
		b.put("id", ch.id());
		b.put("item", item);
		NetSession.sendEvent(b);
	}

	//a searched cell ("chk", with the searching cell) or a ripple in the water ("rip")
	public static void cell( String kind, int pos, int source ){
		if (!sending()) return;
		Bundle b = event(kind);
		b.put("c", pos);
		b.put("src", source);
		NetSession.sendEvent(b);
	}

	public static void flash( int color, boolean lightmode ){
		if (!sending()) return;
		Bundle b = event("flash");
		b.put("c", color);
		b.put("lm", lightmode);
		NetSession.sendEvent(b);
	}

	public static void shake( float magnitude, float duration ){
		if (!sending()) return;
		Bundle b = event("shake");
		b.put("p", new float[]{ magnitude, duration });
		NetSession.sendEvent(b);
	}

	public static void jump( Char ch, int from, int to, float height, float duration ){
		if (!sending() || ch == null) return;
		Bundle b = event("jump");
		b.put("id", ch.id());
		b.put("f", from);
		b.put("to", to);
		b.put("p", new float[]{ height, duration });
		NetSession.sendEvent(b);
	}

	public static void install(){
		Emitter.startListener = new Emitter.StartListener() {
			@Override
			public void started( Emitter emitter, Emitter.Factory factory, float interval, int quantity, float delay ) {
				emitted( emitter, factory, interval, quantity, delay );
			}
		};
		Sample.playListener = new Sample.PlayListener() {
			@Override
			public void played( Object id, float leftVolume, float rightVolume, float pitch ) {
				if (!sending() || !(id instanceof String) || Assets.Sounds.CLICK.equals(id)) return;
				Bundle b = event("snd");
				b.put("id", (String) id);
				b.put("v", new float[]{leftVolume, rightVolume, pitch});
				NetSession.sendEvent(b);
			}
		};
	}

	public static void move( Char ch, int from, int to ){
		if (!sending() || ch == null) return;
		Bundle b = event("move");
		b.put("id", ch.id());
		b.put("f", from);
		b.put("to", to);
		NetSession.sendEvent(b);
	}

	//kind is a for attack, o for operate, z for zap
	public static void anim( Char ch, String kind, int cell ){
		if (!sending() || ch == null) return;
		Bundle b = event("anim");
		b.put("id", ch.id());
		b.put("k", kind);
		b.put("c", cell);
		NetSession.sendEvent(b);
	}

	public static void status( Char ch, int color, String text, int icon ){
		if (!sending() || ch == null) return;
		Bundle b = event("stat");
		b.put("id", ch.id());
		b.put("col", color);
		b.put("txt", text);
		b.put("ic", icon);
		NetSession.sendEvent(b);
	}

	public static void bolt( int type, PointF from, PointF to ){
		if (!sending()) return;
		Bundle b = event("bolt");
		b.put("type", type);
		b.put("p", new float[]{from.x, from.y, to.x, to.y});
		NetSession.sendEvent(b);
	}

	//the symbol over a character (haste, food, vision...), see SpellSprite
	public static void spell( Char ch, int index, float r, float g, float b ){
		if (!sending() || ch == null) return;
		Bundle e = event("spell");
		e.put("id", ch.id());
		e.put("i", index);
		e.put("c", new float[]{r, g, b});
		NetSession.sendEvent(e);
	}

	public static void missile( PointF from, PointF to, Item item ){
		if (!sending()) return;
		Bundle b = event("miss");
		b.put("p", new float[]{from.x, from.y, to.x, to.y});
		if (item != null) b.put("item", MissileLook.of(item));
		NetSession.sendEvent(b);
	}

	private static CharSprite spriteOf( int id ){
		Actor a = Actor.findById(id);
		return a instanceof Char ? ((Char) a).sprite : null;
	}

	//client: how many events of each kind arrived and were shown, for the debug interface ("evstats")
	public static final java.util.TreeMap<String, Integer> applied = new java.util.TreeMap<>();

	//client: shows an event in the running scene
	public static void apply( Bundle m ){
		if (Dungeon.level == null) return;
		synchronized (applied){
			String kind = m.getString(KIND);
			applied.put(kind, applied.containsKey(kind) ? applied.get(kind) + 1 : 1);
		}
		CharSprite s;
		switch (m.getString(KIND)){
			case "snd":
				float[] v = m.getFloatArray("v");
				Sample.INSTANCE.play(m.getString("id"), v[0], v[1], v[2]);
				break;
			case "move":
				s = spriteOf(m.getInt("id"));
				int from = m.getInt("f"), to = m.getInt("to");
				if (s == null || s.ch == null || to < 0 || to >= Dungeon.level.length()) return;
				s.ch.pos = to;
				if (s.visible && s.parent != null) {
					s.move(from, to);
				} else {
					s.place(to);
				}
				break;
			case "anim":
				s = spriteOf(m.getInt("id"));
				if (s == null || s.ch == null || !s.visible) return;
				s.playRemote(m.getString("k"), m.getInt("c"));
				break;
			case "stat":
				s = spriteOf(m.getInt("id"));
				if (s != null) s.showStatusWithIcon(m.getInt("col"), m.getString("txt"), m.getInt("ic"));
				break;
			case "bolt":
				Group g = GameScene.effectsGroup();
				float[] p = m.getFloatArray("p");
				if (g == null || p == null) return;
				((MagicMissile) g.recycle(MagicMissile.class)).reset(m.getInt("type"),
						new PointF(p[0], p[1]), new PointF(p[2], p[3]), null);
				break;
			case "spell":
				s = spriteOf(m.getInt("id"));
				float[] c = m.getFloatArray("c");
				if (s == null || s.ch == null || c == null) return;
				SpellSprite.show(s.ch, m.getInt("i"), c[0], c[1], c[2]);
				break;
			case "emit": {
				registerFactories();
				Emitter.Factory f;
				if (m.contains("splash")){
					float[] sp = m.getFloatArray("splash");
					f = Splash.factory( (int) sp[0], sp[1], sp[2] );
				} else {
					f = factoriesByName.get( m.getString("f") );
				}
				float[] ep = m.getFloatArray("p");
				Emitter e = GameScene.emitter();
				if (f == null || ep == null || e == null) return;
				if (m.contains("id")){
					CharSprite target = spriteOf( m.getInt("id") );
					if (target == null) return;
					if (ep[2] > 0 || ep[3] > 0 || ep[0] != 0 || ep[1] != 0) e.pos( target, ep[0], ep[1], ep[2], ep[3] );
					else e.pos( target );
				} else if (m.contains("r")){
					float[] r = m.getFloatArray("r");
					e.pos( r[0], r[1], r[2], r[3] );
				} else {
					e.pos( ep[0], ep[1], ep[2], ep[3] );
				}
				e.fillTarget = m.getBoolean("fill");
				e.startDelayed( f, ep[4], m.getInt("q"), ep[5] );
				break;
			}
			case "beam": {
				float[] bp = m.getFloatArray("p");
				PointF bFrom = new PointF(bp[0], bp[1]), bTo = new PointF(bp[2], bp[3]);
				Beam beam;
				switch (m.getString("k")){
					case "DeathRay": beam = new Beam.DeathRay(bFrom, bTo); break;
					case "LightRay": beam = new Beam.LightRay(bFrom, bTo); break;
					case "SunRay": beam = new Beam.SunRay(bFrom, bTo); break;
					case "HealthRay": beam = new Beam.HealthRay(bFrom, bTo); break;
					default: return;
				}
				GameScene.effect(beam);
				break;
			}
			case "light": {
				float[] lp = m.getFloatArray("p");
				ArrayList<Lightning.Arc> arcs = new ArrayList<>();
				for (int i = 0; i + 3 < lp.length; i += 4){
					arcs.add(new Lightning.Arc(new PointF(lp[i], lp[i+1]), new PointF(lp[i+2], lp[i+3])));
				}
				Group lg = GameScene.effectsGroup();
				if (lg != null) lg.add(new Lightning(arcs, null));
				break;
			}
			case "flare": {
				float[] fc = m.getFloatArray("c");
				Flare flare = new Flare(m.getInt("n"), m.getFloat("r"));
				flare.color(((int)(fc[0]*255) << 16) | ((int)(fc[1]*255) << 8) | (int)(fc[2]*255), m.getBoolean("lm"));
				if (m.contains("id")){
					CharSprite target = spriteOf(m.getInt("id"));
					if (target != null && target.parent != null) flare.show(target, fc[3]);
				} else if (m.contains("at") && GameScene.effectsGroup() != null){
					float[] at = m.getFloatArray("at");
					flare.show(GameScene.effectsGroup(), new PointF(at[0], at[1]), fc[3]);
				}
				break;
			}
			case "mark": {
				s = spriteOf(m.getInt("id"));
				if (s == null || s.ch == null || s.parent == null) return;
				if (m.getString("k").equals("wound")) Wound.hit(s.ch, m.getFloat("a"));
				else Surprise.hit(s.ch, m.getFloat("a"));
				break;
			}
			case "ench": {
				s = spriteOf(m.getInt("id"));
				Item enchanted = (Item) m.get("item");
				if (s == null || s.ch == null || enchanted == null) return;
				Enchanting.show(s.ch, enchanted);
				break;
			}
			case "chk":
				GameScene.checkedCell(m.getInt("c"), m.getInt("src"));
				break;
			case "rip":
				GameScene.ripple(m.getInt("c"));
				break;
			case "flash":
				GameScene.flash(m.getInt("c"), m.getBoolean("lm"));
				break;
			case "shake": {
				float[] sh = m.getFloatArray("p");
				PixelScene.shakeLocal(sh[0], sh[1]);
				break;
			}
			case "jump": {
				s = spriteOf(m.getInt("id"));
				float[] jp = m.getFloatArray("p");
				if (s == null || s.ch == null || s.parent == null || !s.visible) return;
				s.jump(m.getInt("f"), m.getInt("to"), jp[0], jp[1], () -> {});
				break;
			}
			case "miss":
				Group eg = GameScene.effectsGroup();
				float[] mp = m.getFloatArray("p");
				if (eg == null || mp == null) return;
				Item item = m.contains("item") ? (Item) m.get("item") : null;
				((MissileSprite) eg.recycle(MissileSprite.class)).reset(
						new PointF(mp[0], mp[1]), new PointF(mp[2], mp[3]), item, null);
				break;
		}
	}
}
