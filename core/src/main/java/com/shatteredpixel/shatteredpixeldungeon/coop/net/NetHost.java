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

import com.shatteredpixel.shatteredpixeldungeon.sprites.CharSprite;
import com.shatteredpixel.shatteredpixeldungeon.actors.mobs.Mob;
import com.shatteredpixel.shatteredpixeldungeon.Badges;
import com.shatteredpixel.shatteredpixeldungeon.Dungeon;
import com.shatteredpixel.shatteredpixeldungeon.GamesInProgress;
import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.actors.Actor;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Hero;
import com.shatteredpixel.shatteredpixeldungeon.actors.hero.Talent;
import com.shatteredpixel.shatteredpixeldungeon.coop.BalanceParam;
import com.shatteredpixel.shatteredpixeldungeon.coop.CoopInput;
import com.shatteredpixel.shatteredpixeldungeon.coop.CoopRules;
import com.shatteredpixel.shatteredpixeldungeon.coop.CoopOverlay;
import com.shatteredpixel.shatteredpixeldungeon.coop.EarlyChoice;
import com.shatteredpixel.shatteredpixeldungeon.coop.CoopUI;
import com.shatteredpixel.shatteredpixeldungeon.coop.Party;
import com.shatteredpixel.shatteredpixeldungeon.coop.bot.BotPartner;
import com.shatteredpixel.shatteredpixeldungeon.items.Item;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.CellSelector;
import com.shatteredpixel.shatteredpixeldungeon.scenes.GameScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.TitleScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.ActionIndicator;
import com.shatteredpixel.shatteredpixeldungeon.ui.Button;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.shatteredpixel.shatteredpixeldungeon.utils.GLog;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndBag;
import com.shatteredpixel.shatteredpixeldungeon.windows.WndOptions;
import com.watabou.input.KeyEvent;
import com.watabou.noosa.Camera;
import com.watabou.noosa.Game;
import com.watabou.utils.Bundle;
import com.watabou.utils.Callback;
import com.watabou.utils.StateTree;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * The host side of an online game: runs the game, sends states and prompts, applies the client's intents (4.1).
 */
public class NetHost {

	//the difficulty player 2 was told last: easy or medium, -2 nothing yet
	private static int sentDifficulty = -2;

	//player 2 sees the difficulty the host has chosen for the new game
	public static void sendDifficulty(){
		if (!clientWelcomed || inGame()) return;
		int value = BalanceParam.offeredChoice().ordinal();
		if (value == sentDifficulty) return;
		sentDifficulty = value;
		Bundle b = NetSession.message("diff");
		b.put("d", value);
		NetSession.send(b);
	}

	//class chosen by the client in the lobby, -1 if none yet
	public static int clientClass = -1;
	public static String clientName = "";
	//true once the client has introduced itself with a matching version
	public static boolean clientWelcomed = false;
	//true once a game was running during this session
	public static boolean gameStarted = false;
	//false if the port couldn't be opened
	public static boolean listening = false;

	//set when the state changed and should be sent
	private static volatile boolean dirty = false;
	//the marks of the heroes' actions go to the client as soon as they change, a state can be far off:
	//it is only captured while the game waits, and not at all for a goal set in the partner's turn.
	//The version keeps a state which was captured earlier from replacing a newer mark
	private static int[] sentPlans = null;
	private static volatile int plansVersion = 0;
	//increased whenever a hero starts waiting for input, intents must name the current turn (docs/networking.md, 2.5)
	private static volatile int turn = 0;
	private static int lastIntent = 0;

	private static int lastDepth = -1, lastBranch = -1;
	private static long lastCapture = 0;
	private static final Object captureLock = new Object();

	private static float windowCheck = 0;

	private static int nextPromptId = 1;
	private static final LinkedHashMap<Integer, Prompt> prompts = new LinkedHashMap<>();

	private static WndOptions lostWindow;
	//the connection is lost: states, logs and prompts aren't queued until it is back
	private static boolean partnerAway = false;
	private static long noPartnerSince = 0;
	//the client's choice for fast forward (CoopRules.fastForward)
	public static volatile boolean clientFastForward = false;

	private static abstract class Prompt {
		Hero hero;
		abstract Bundle encode( int id );
	}

	private static class CellPrompt extends Prompt {
		CellSelector.Listener listener;
		@Override
		Bundle encode( int id ) {
			Bundle b = NetSession.message("pcell");
			b.put("id", id);
			String text = listener.prompt();
			b.put("text", text == null ? "" : text);
			return b;
		}
	}

	private static class ItemPrompt extends Prompt {
		WndBag.ItemSelector selector;
		@Override
		Bundle encode( int id ) {
			Bundle b = NetSession.message("pitem");
			b.put("id", id);
			String text = selector.textPrompt();
			b.put("text", text == null ? "" : text);
			ArrayList<Integer> ids = new ArrayList<>();
			for (Item i : hero.belongings){
				if (selector.itemSelectable(i)) ids.add(i.itemId());
			}
			int[] arr = new int[ids.size()];
			for (int i = 0; i < arr.length; i++) arr[i] = ids.get(i);
			b.put("ids", arr);
			return b;
		}
	}

	private static class WindowPrompt extends Prompt {
		Window wnd;
		String last = "";
		ArrayList<Button> buttons = new ArrayList<>();
		@Override
		Bundle encode( int id ) {
			WindowCodec.Result r = WindowCodec.encode(wnd);
			buttons = r.buttons;
			last = r.bundle.toString();
			Bundle b = NetSession.message("pwnd");
			b.put("id", id);
			b.put("wnd", r.bundle);
			return b;
		}
	}

	public static final PlayerPrompt REMOTE = new PlayerPrompt() {
		@Override
		public void selectCell( Hero who, CellSelector.Listener listener ) {
			CellPrompt p = new CellPrompt();
			p.hero = who;
			p.listener = listener;
			addPrompt(p);
		}

		@Override
		public void selectItem( Hero who, WndBag.ItemSelector selector ) {
			ItemPrompt p = new ItemPrompt();
			p.hero = who;
			p.selector = selector;
			addPrompt(p);
		}

		@Override
		public void show( final Hero who, final Window wnd ) {
			//the window is never shown here, it only exists to run its logic
			wnd.active = false;
			Camera.remove(wnd.camera);
			KeyEvent.removeKeyListener(wnd);
			WindowPrompt p = new WindowPrompt();
			p.hero = who;
			p.wnd = wnd;
			addPrompt(p);
		}
	};

	private static synchronized void addPrompt( final Prompt p ){
		final int id = nextPromptId++;
		//prompts are encoded and sent on the render thread, like windows would be shown
		Game.runOnRenderThread(new Callback() {
			@Override
			public void call() {
				synchronized (NetHost.class) {
					prompts.put(id, p);
				}
				//the state the prompt refers to goes first, the reliable channel keeps the order.
				//While the partner is away, the prompt waits and is sent when they are back.
				if (clientWelcomed && !partnerAway){
					captureIfIdle();
					NetSession.send(p.encode(id));
				}
			}
		});
	}

	//player 2 is the bot of this device (BotPartner): the game runs as for an online game, but without a network
	public static boolean bot = false;

	public static void startBot(){
		if (Net.isOnline()) Net.stopAll();
		reset();
		bot = true;
		BotPartner.reset();
		PlayerPrompts.install();
		PlayerPrompts.setRemote(BotPartner.PROMPT);
	}

	private static void reset(){
		Net.mode = Net.Mode.HOST;
		Net.localHeroIndex = 0;
		clientClass = -1;
		clientName = "";
		clientWelcomed = false;
		gameStarted = false;
		lostWindow = null;
		partnerAway = false;
		synchronized (NetHost.class) {
			prompts.clear();
		}
	}

	public static void start( int port ){
		reset();
		bot = false;
		PlayerPrompts.install();
		PlayerPrompts.setRemote(REMOTE);
		NetEvents.install();
		NetSession.setHandler(new NetSession.Handler() {
			@Override
			public void onMessage( Bundle msg ) {
				NetHost.onMessage(msg);
			}

			@Override
			public void onState( StateSync.Update update ) {
				//the host never receives states
			}
		});
		listening = NetSession.host(port);
	}

	//ends the online game, everything which was waiting for the other player is shown here instead
	public static void stop(){
		//stopped on purpose, there is nothing to host again
		SPDSettings.coopHostSlot(-1);
		NetSession.send(NetSession.message("bye"));
		NetSession.close();
		Net.mode = Net.Mode.NONE;
		bot = false;
		PlayerPrompts.setRemote(null);
		clientWelcomed = false;
		listening = false;
		resolvePromptsLocally();
	}

	//the invite with all current addresses of this device, null if not hosting
	public static CoopInvite invite(){
		NetLink link = NetSession.link();
		if (link == null || !link.isHost()) return null;
		//the brokers the host is really on, even if the player changed the list since hosting started
		return CoopInvite.host(link.candidates(), link.relayUrls());
	}

	//true once the public address is known (or can't be found), so the invite is complete
	public static boolean inviteReady(){
		NetLink link = NetSession.link();
		return link != null && link.publicCandidate() != null;
	}

	//makes all shared invites useless and starts hosting again with a new one
	public static void renewInvite(){
		CoopInvite.renewHostKey();
		if (Net.isHost()){
			stop();
			start(Net.DEFAULT_PORT);
		}
	}

	//the client couldn't reach us and sent its addresses back, both sides now open their NATs
	public static boolean receiveAnswer( String text ){
		NetLink link = NetSession.link();
		if (link == null || !link.isHost()) return false;
		ArrayList<String> candidates = link.invite().decodeAnswer(text);
		if (candidates == null || candidates.isEmpty()) return false;
		Net.debug("punching towards " + candidates);
		link.punch(candidates);
		return true;
	}

	private static void resolvePromptsLocally(){
		ArrayList<Prompt> open;
		synchronized (NetHost.class) {
			open = new ArrayList<>(prompts.values());
			prompts.clear();
		}
		for (Prompt p : open){
			if (p instanceof CellPrompt){
				GameScene.selectCellLocal(((CellPrompt) p).listener);
			} else if (p instanceof ItemPrompt){
				GameScene.selectItemLocal(((ItemPrompt) p).selector);
			} else if (p instanceof WindowPrompt){
				Window w = ((WindowPrompt) p).wnd;
				if (w.isDestroyed()) continue;
				w.active = true;
				Camera.add(w.camera);
				KeyEvent.addKeyListener(w);
				GameScene.showLocal(w);
			}
		}
	}

	public static boolean inGame(){
		return !gameEnded && Party.inRun() && ShatteredPixelDungeon.scene() instanceof GameScene;
	}

	//after a game over the scene still shows the run: a client joining then waits in the lobby
	//until the host has loaded the last save or started a new game (GameScene.create)
	public static boolean gameEnded = false;

	private static Hero remoteHero(){
		for (Hero h : Party.heroes){
			if (Party.isRemote(h)) return h;
		}
		return null;
	}

	//what the host chose in the hosting window: -1 nothing yet, 0 a new game, 1 continue a saved one
	public static int choice = -1;

	//player 2 learns whether a saved game is continued (heroes fixed) or a new one started
	public static void tellContinuing( boolean continuing ){
		choice = continuing ? 1 : 0;
		Bundle b = NetSession.message("cont");
		b.put("on", continuing);
		NetSession.send(b);
	}

	private static void onMessage( Bundle m ){
		String type = m.getString(NetSession.TYPE);
		switch (type){
			case NetSession.CONNECTED:
				//a new session, nothing is known about the client until it says hello
				clientWelcomed = false;
				break;
			case "hello":
				NetBag.reset();
				if (m.getInt("version") != Game.versionCode){
					Bundle r = NetSession.message("reject");
					r.put("reason", "version");
					NetSession.send(r);
					return;
				}
				clientName = m.getString("name");
				clientWelcomed = true;
				sentDifficulty = -2;
				partnerAway = false;
				lastIntent = 0;
				closeLostWindow();
				Bundle w = NetSession.message("welcome");
				w.put("hero", 1);
				w.put("ingame", inGame());
				NetSession.send(w);
				//joined before the game: player 2 waits for the host's choice, or learns it right away
				if (!inGame() && choice >= 0) tellContinuing(choice == 1);
				//the host must not miss it, maybe they are still in the messenger
				CoopUI.announce(Messages.get(NetHost.class, inGame() ? "partner_back" : "partner_joined"),
						CoopUI.logColor(1));
				Game.platform.setOnlineSession(true, Messages.get(Net.class, "service_title"),
						Messages.get(NetHost.class, "service_connected"));
				if (inGame()){
					//reconnect: the client gets the current state and everything which is waiting for them
					StateSync.requestKeyframe();
					dirty = true;
					captureIfIdle();
					resendPrompts();
					GLog.p(CoopUI.systemLog(Messages.get(NetHost.class, "reconnected")));
				}
				break;
			case "lobby":
				clientClass = m.getInt("cls");
				break;
			case "ff":
				clientFastForward = m.getBoolean("on");
				break;
			case "resync":
				//the client's copy of the state is broken, it gets the whole state again
				StateSync.requestKeyframe();
				dirty = true;
				captureIfIdle();
				//a rebuilt scene also lost the windows which wait for the client
				if (m.getBoolean("scene")) resendPrompts();
				break;
			case "intent":
				handleIntent(m.getBundle("i"));
				break;
			case "answer":
				handleAnswer(m);
				afterRemoteInput();
				break;
			case "chat":
				NetChat.received(m.getString("text"), 1);
				break;
			case "ping":
				NetChat.pinged(m.getInt("cell"), 1);
				break;
			case "bag":
				NetBag.received(m);
				break;
			case NetSession.DEGRADED:
				if (clientWelcomed && inGame() && !NetSession.newerStateWaiting()) GLog.w(CoopUI.systemLog(Messages.get(NetHost.class, "degraded")));
				break;
			case NetSession.RESTORED:
				if (clientWelcomed && inGame() && !NetSession.newerStateWaiting()) GLog.p(CoopUI.systemLog(Messages.get(NetHost.class, "restored")));
				closeLostWindow();
				if (partnerAway && clientWelcomed){
					//nothing was sent while the partner was away, they get everything again
					partnerAway = false;
					StateSync.requestKeyframe();
					dirty = true;
					captureIfIdle();
					resendPrompts();
				}
				break;
			case "bye":
			case NetSession.DISCONNECTED:
				boolean left = "bye".equals(type) || m.getInt("reason") == NetLink.REASON_LEFT;
				if (clientWelcomed && inGame()){
					showLostWindow();
					partnerAway = true;
				}
				//the partner left on purpose or the session is over: they are gone until they connect again.
				//A plain loss can still recover (same session), then they stay welcome.
				if (left || m.getBoolean("closed")){
					clientWelcomed = false;
					clientClass = -1;
				}
				break;
		}
	}

	//applies an intent of the client, if it belongs to the current turn, and always answers it
	private static void handleIntent( Bundle intent ){
		int iid = intent.getInt(CoopInput.IID);
		//a copy of an intent which was already handled
		if (iid != 0 && iid <= lastIntent) return;
		if (iid != 0) lastIntent = iid;

		Hero h = remoteHero();
		boolean takesTurn = CoopInput.takesTurn(intent.getString(CoopInput.TYPE));
		boolean ok = inGame() && h != null;
		boolean asked = Actor.currentActor() == h && h != null && h.ready && Actor.threadWaiting();
		//chosen before the game asked this hero, maybe it does by now
		boolean early = ok && takesTurn && !asked && intent.getBoolean(CoopInput.EARLY);
		if (early){
			ok = EarlyChoice.open(h) && CoopInput.valid(h, intent);
			if (ok) EarlyChoice.choose(h, intent);
		} else if (ok && takesTurn && intent.getBoolean(CoopInput.EARLY)){
			ok = turn - intent.getInt(CoopInput.TURN) <= 1;
		} else if (ok && takesTurn){
			ok = intent.getInt(CoopInput.TURN) == turn && Actor.currentActor() == h && h.ready && Actor.threadWaiting();
		}
		int promptsBefore;
		synchronized (NetHost.class){ promptsBefore = nextPromptId; }
		if (ok && !early){
			PlayerPrompts.beginIntent(h);
			try {
				CoopInput.applyRemote(h, intent);
			} finally {
				PlayerPrompts.endIntent();
			}
			afterRemoteInput();
		} else if (!ok){
			Net.debug("intent " + iid + " rejected, turn " + intent.getInt(CoopInput.TURN) + " is " + turn);
		}

		if (iid != 0){
			Bundle r = NetSession.message("ir");
			r.put("iid", iid);
			r.put("ok", ok);
			//true if the hero still waits for input, e.g. because the target couldn't be reached
			r.put("again", h != null && Actor.currentActor() == h && h.ready);
			r.put("turn", turn);
			//the points the hero really has now, the client shows nothing before
			if (ok && CoopInput.T_TALENT.equals(intent.getString(CoopInput.TYPE))){
				r.put("points", h.pointsInTalent(intent.getEnum(CoopInput.TALENT, Talent.class)));
			}
			//the intent opened a prompt (e.g. the target of a wand), which follows this answer
			synchronized (NetHost.class){ r.put("prompt", nextPromptId != promptsBefore); }
			captureIfIdle();
			sendPlans();
			NetSession.send(r);
		}
	}

	private static void resendPrompts(){
		ArrayList<Map.Entry<Integer, Prompt>> open;
		synchronized (NetHost.class) {
			open = new ArrayList<>(prompts.entrySet());
		}
		for (Map.Entry<Integer, Prompt> e : open){
			NetSession.send(e.getValue().encode(e.getKey()));
		}
	}

	private static void handleAnswer( Bundle m ){
		int id = m.getInt("id");
		Prompt p;
		synchronized (NetHost.class) {
			p = prompts.get(id);
			if (p == null) return;
			if (!(p instanceof WindowPrompt)) prompts.remove(id);
		}
		PlayerPrompts.beginIntent(p.hero);
		try {
			if (p instanceof CellPrompt){
				((CellPrompt) p).listener.onSelect(m.contains("cell") ? m.getInt("cell") : null);
			} else if (p instanceof ItemPrompt){
				ItemPrompt ip = (ItemPrompt) p;
				Item item = m.contains("item") ? CoopInput.findItem(p.hero, m.getInt("item")) : null;
				if (item != null && !ip.selector.itemSelectable(item)) item = null;
				ip.selector.onSelect(item);
			} else {
				WindowPrompt wp = (WindowPrompt) p;
				if (wp.wnd.isDestroyed()) return;
				if (m.contains("btn")){
					int idx = m.getInt("btn");
					if (idx >= 0 && idx < wp.buttons.size() && wp.buttons.get(idx).active){
						wp.buttons.get(idx).remoteClick();
					}
				} else if (m.getBoolean("back")){
					wp.wnd.onBackPressed();
				}
			}
		} finally {
			PlayerPrompts.endIntent();
		}
	}

	private static void afterRemoteInput(){
		dirty = true;
		checkWindows();
	}

	//sends changed windows again and tells the client about closed ones
	private static void checkWindows(){
		ArrayList<Map.Entry<Integer, Prompt>> open;
		synchronized (NetHost.class) {
			open = new ArrayList<>(prompts.entrySet());
		}
		for (Map.Entry<Integer, Prompt> e : open){
			if (!(e.getValue() instanceof WindowPrompt)) continue;
			WindowPrompt wp = (WindowPrompt) e.getValue();
			if (wp.wnd.isDestroyed()){
				synchronized (NetHost.class) {
					prompts.remove(e.getKey());
				}
				Bundle b = NetSession.message("pclose");
				b.put("id", e.getKey());
				NetSession.send(b);
			} else {
				String before = wp.last;
				Bundle b = wp.encode(e.getKey());
				if (!wp.last.equals(before)) NetSession.send(b);
			}
		}
	}

	//render thread
	private static void sendPlans(){
		if (!clientWelcomed || partnerAway || !inGame() || !Party.isCoop()) return;
		int[] current = CoopOverlay.plans();
		if (Arrays.equals(current, sentPlans)) return;
		sentPlans = current;
		Bundle b = NetSession.message("plans");
		b.put("p", current);
		b.put("v", ++plansVersion);
		NetSession.send(b);
	}

	//called on the actor thread when a hero starts waiting for input
	public static void onHeroReady( Hero hero ){
		turn++;
		dirty = true;
	}

	public static void markDirty(){
		dirty = true;
	}

	//the hero the game waits for, if the actor thread is really idle. Only then nothing changes the state.
	private static Hero idleHero(){
		Actor cur = Actor.currentActor();
		if (cur instanceof Hero && ((Hero) cur).ready && Actor.threadWaiting()) return (Hero) cur;
		return null;
	}

	//render thread: sends the state right away if the game waits for input
	private static void captureIfIdle(){
		if (!clientWelcomed || partnerAway || !inGame() || !Party.isCoop()) return;
		Hero waiting = idleHero();
		if (waiting == null) return;
		dirty = false;
		capture(waiting);
	}

	/**
	 * Called on the actor thread between two turns. While the game is busy for a while
	 * (resting, walking, monsters acting), the client gets an intermediate state once per second.
	 */
	public static void betweenActs(){
		CoopRules.applyPendingPlans();
		if (!clientWelcomed || partnerAway || !Party.isCoop()) return;
		long now = System.currentTimeMillis();
		if (now - lastCapture < 1000 || !inGame()) return;
		capture(null);
	}

	private static void capture( Hero waiting ){
		synchronized (captureLock){
			long start = System.nanoTime();
			lastCapture = System.currentTimeMillis();
			try {
				Bundle game = Dungeon.gameBundle();
				//changes every time and means nothing to the client
				game.remove("last_played");
				TreeMap<String, StateTree.Node> m = new TreeMap<>();
				m.put("g", game.toTree());
				m.put("l", Dungeon.levelBundle().toTree());

				Bundle meta = new Bundle();
				meta.put("turn", waiting != null ? turn : -1);
				meta.put("wait", waiting != null ? Party.indexOf(waiting) : -1);
				meta.put("early", waiting != null ? EarlyChoice.openIndex() : -1);
				meta.put("depth", Dungeon.depth);
				meta.put("branch", Dungeon.branch);
				String[] actions = new String[Party.size()];
				for (int i = 0; i < actions.length; i++){
					ActionIndicator.Action a = ActionIndicator.actionOf(Party.get(i));
					actions[i] = a == null ? "" : a.getClass().getName();
				}
				meta.put("actions", actions);
				meta.put("plans", CoopOverlay.plans());
				meta.put("pv", plansVersion);
				//an interrupted walk which can be continued (resume button), it isn't part of the save
				boolean[] resumable = new boolean[Party.size()];
				for (int i = 0; i < resumable.length; i++) resumable[i] = Party.get(i).lastAction != null;
				meta.put("resumable", resumable);

				//what the monsters look like, see CharSprite.pose()
				ArrayList<String> poses = new ArrayList<>();
				for (Mob mob : Dungeon.level.mobs){
					CharSprite s = mob.sprite;
					if (s != null) poses.add(mob.id() + ":" + s.pose() + ":" + (s.flipHorizontal ? 1 : 0));
				}
				meta.put("poses", poses.toArray(new String[0]));

				long built = System.nanoTime();
				boolean levelChanged = Dungeon.depth != lastDepth || Dungeon.branch != lastBranch;
				lastDepth = Dungeon.depth;
				lastBranch = Dungeon.branch;
				StateSync.send(StateTree.Obj.of(m), meta, levelChanged);
				Net.debug("captured in " + (System.nanoTime() - start) / 1000000 + " ms (bundles " + (built - start) / 1000000 + " ms)" + (waiting == null ? " (busy)" : ""));
			} catch (Exception e){
				//e.g. the state changed while it was read. It is sent again with the next chance.
				dirty = true;
				Net.debug("capture failed: " + e);
				Game.reportException(e);
			}
		}
	}

	//called every frame on the render thread
	//the game is saved every 30 s, so that a crash of the host loses little (normally it is only
	//saved on a new floor or when the app pauses)
	private static final long AUTOSAVE_INTERVAL = 30000;
	private static long lastAutosave = 0;

	private static void autosave(){
		long now = System.currentTimeMillis();
		if (lastAutosave == 0) lastAutosave = now;
		//only while nothing in the game moves: the actor thread waits for a hero
		if (now - lastAutosave < AUTOSAVE_INTERVAL || !Actor.threadWaiting()) return;
		lastAutosave = now;
		try {
			Dungeon.saveAll();
			Net.debug("autosave");
		} catch (Exception e){
			Game.reportException(e);
		}
	}

	public static void update(){
		if (!inGame()) return;
		if (!gameStarted || SPDSettings.coopHostSlot() != GamesInProgress.curSlot){
			//remembered, so that the game can be hosted again after a crash
			SPDSettings.coopHostSlot(GamesInProgress.curSlot);
			SPDSettings.coopHostBot(bot);
		}
		gameStarted = true;
		autosave();
		if (!bot) EarlyChoice.update();
		if (bot){
			BotPartner.update();
			return;
		}
		if (!clientWelcomed){
			//nobody is connected but the game waits for player 2 (e.g. hosted again after a crash):
			//after a while the host gets the choice to wait or to continue on this device
			if (Net.partnerTurn()){
				long now = System.currentTimeMillis();
				if (noPartnerSince == 0) noPartnerSince = now;
				else if (now - noPartnerSince > 20000 && lostWindow == null) showLostWindow();
			} else {
				noPartnerSince = 0;
			}
			return;
		}
		noPartnerSince = 0;

		windowCheck -= Game.elapsed;
		if (windowCheck <= 0){
			windowCheck = 0.25f;
			checkWindows();
		}

		//the state is only sent while the game waits for a hero, so it can't change while it is read
		if (dirty && Party.isCoop()) captureIfIdle();
		sendPlans();
	}

	public static void forwardLog( String text ){
		if (!clientWelcomed || partnerAway) return;
		Bundle b = NetSession.message("log");
		b.put("text", text);
		NetSession.send(b);
	}

	public static void forwardBadge( Badges.Badge badge ){
		if (!clientWelcomed) return;
		Bundle b = NetSession.message("badge");
		b.put("name", badge.name());
		NetSession.send(b);
	}

	public static void gameOver(){
		gameOver(false);
	}

	public static void gameOver( boolean won ){
		SPDSettings.coopHostSlot(-1);
		if (!clientWelcomed){
			gameEnded = true;
			return;
		}
		//the client sees the final state first (the reliable channel keeps the order)
		if (inGame() && Party.isCoop()) capture(null);
		gameEnded = true;
		Bundle b = NetSession.message("gameover");
		b.put("won", won);
		NetSession.send(b);
		//the client leaves now, that is no lost connection
		clientWelcomed = false;
	}

	public static void onPause(){
		if (clientWelcomed) NetSession.send(NetSession.message("pause"));
	}

	public static void onResume(){
		if (clientWelcomed) NetSession.send(NetSession.message("resume"));
	}

	private static void closeLostWindow(){
		if (lostWindow != null){
			lostWindow.hide();
			lostWindow = null;
		}
	}

	private static void showLostWindow(){
		if (lostWindow != null) return;
		lostWindow = new WndOptions(
				Messages.get(NetHost.class, "lost_title"),
				Messages.get(NetHost.class, "lost"),
				Messages.get(NetHost.class, "wait"),
				Messages.get(NetHost.class, "save_quit")){
			@Override
			protected void onSelect( int index ) {
				lostWindow = null;
				//waiting: asked again after the next 20 s without player 2
				noPartnerSince = System.currentTimeMillis();
				if (index == 1){
					//coop fork, online only: no playing on with both heroes on this device. The run is saved,
					//the title screen ends hosting; the host continues it later from "Online-Spiel hosten".
					try {
						Dungeon.saveAll();
					} catch (IOException e) {
						ShatteredPixelDungeon.reportException(e);
					}
					stop();
					ShatteredPixelDungeon.switchNoFade(TitleScene.class);
				}
			}

			@Override
			public void onBackPressed() {
				//a choice is needed
			}
		};
		GameScene.showLocal(lostWindow);
	}
}
