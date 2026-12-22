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
package com.shatteredpixel.shatteredpixeldungeon.windows;

import com.shatteredpixel.shatteredpixeldungeon.SPDSettings;
import com.shatteredpixel.shatteredpixeldungeon.ShatteredPixelDungeon;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.CoopInvite;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.Net;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetClient;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetLink;
import com.shatteredpixel.shatteredpixeldungeon.coop.net.NetSession;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.HeroSelectScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.ui.RedButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;
import com.watabou.noosa.Game;

import java.nio.charset.StandardCharsets;

/**
 * Online coop lobby of the client: joining with an invite, the connection state and the choice of the hero.
 */
public class WndNetJoin extends Window {

	private static final int WIDTH = 130;
	private static final int GAP = 2;
	private static final int BTN_HEIGHT = 18;

	//after this long without an answer the player can send their addresses to the host
	//direct addresses and the relays both had time by then
	private static final long ANSWER_AFTER = 8000;

	private RenderedTextBlock status;
	private RedButton btnAnswer;
	private RedButton btnRetry;
	private RedButton btnCancel;
	private String shownText = null;
	private boolean classChosen = false;

	//asks where the invite comes from. Opening the invite file with the game joins directly.
	public static void ask(){
		final boolean hasLast = CoopInvite.decode(SPDSettings.coopLastInvite()) != null;
		String[] options = hasLast
				? new String[]{Messages.get(WndNetJoin.class, "paste"), Messages.get(WndNetJoin.class, "open"), Messages.get(WndNetJoin.class, "last")}
				: new String[]{Messages.get(WndNetJoin.class, "paste"), Messages.get(WndNetJoin.class, "open")};
		ShatteredPixelDungeon.scene().addToFront(new WndOptions(
				Messages.get(WndNetJoin.class, "title"),
				Messages.get(WndNetJoin.class, "how_to_join"),
				options){
			@Override
			protected void onSelect( int index ) {
				if (index == 0){
					joinWith(Game.platform.clipboardText());
				} else if (index == 1){
					//a chosen invite file arrives like one opened with the game (Net.routeIncoming)
					CoopInvite.openFile();
				} else {
					joinWith(SPDSettings.coopLastInvite());
				}
			}
		});
	}

	//joins with an invite found in the text (file content, message or clipboard)
	public static void joinWith( String text ){
		//also for invites opened from a file, without the coop menu
		Game.platform.requestLocalNetworkAccess();
		CoopInvite invite = CoopInvite.decode(text);
		String error = null;
		if (invite == null){
			error = Messages.get(WndNetJoin.class, "no_invite");
		} else if (invite.protocol != NetLink.PROTOCOL || invite.version != Game.versionCode){
			error = Messages.get(WndNetJoin.class, "wrong_version");
		}
		if (error != null){
			ShatteredPixelDungeon.scene().addToFront(new WndMessage(error));
			return;
		}
		if (Net.isOnline()) Net.stopAll();
		NetClient.join(invite);
		ShatteredPixelDungeon.scene().addToFront(new WndNetJoin());
	}

	public WndNetJoin(){
		super();
		//closing the lobby ends the connection, so only the buttons and the back key do that
		ignoreOutsideTaps();

		RenderedTextBlock title = PixelScene.renderTextBlock(Messages.get(this, "title"), 9);
		title.hardlight(TITLE_COLOR);
		title.maxWidth(WIDTH);
		title.setPos((WIDTH - title.width())/2f, 0);
		add(title);

		status = PixelScene.renderTextBlock(6);
		status.maxWidth(WIDTH);
		status.setPos(0, title.bottom() + 2*GAP);
		add(status);

		btnAnswer = new RedButton(Messages.get(this, "send_answer")){
			@Override
			protected void onClick() {
				shareAnswer();
			}
		};
		add(btnAnswer);

		btnRetry = new RedButton(Messages.get(this, "retry")){
			@Override
			protected void onClick() {
				if (NetClient.invite != null) NetClient.join(NetClient.invite);
				classChosen = false;
			}
		};
		add(btnRetry);

		btnCancel = new RedButton(Messages.get(this, "cancel")){
			@Override
			protected void onClick() {
				NetClient.leave();
				hide();
			}
		};
		add(btnCancel);

		refresh();
	}

	//the host can't be reached: our addresses go back through the messenger, then both sides punch through their NATs
	private void shareAnswer(){
		String answer = NetClient.createAnswer();
		if (answer == null) return;
		String text = Messages.get(this, "answer_text", answer);
		String result = Game.platform.shareFile(CoopInvite.ANSWER_FILE, CoopInvite.MIME_TYPE,
				text.getBytes(StandardCharsets.UTF_8), text);
		if (result != null){
			String msg = result.isEmpty() ? Messages.get(this, "copied") : Messages.get(this, "saved", result);
			ShatteredPixelDungeon.scene().addToFront(new WndMessage(msg));
		}
	}

	//what the connection attempt has found so far, so that a failure can be explained
	private static String diagnosis(){
		NetLink link = NetSession.link();
		if (link == null) return "";
		int direct = NetClient.invite == null ? 0 : NetClient.invite.candidates.size();
		return Messages.get(WndNetJoin.class, "diagnosis", direct, link.relaysConnected(), link.relayCount(),
				link.publicCandidate() == null ? "-" : link.publicCandidate())
				+ (link.symmetricNat() ? "\n" + Messages.get(WndNetHost.class, "nat_symmetric") : "");
	}

	private void layoutButtons(){
		float y = status.bottom() + 3*GAP;
		if (btnAnswer.visible){
			btnAnswer.setRect(0, y, WIDTH, BTN_HEIGHT);
			y = btnAnswer.bottom() + GAP;
		}
		if (btnRetry.visible){
			btnRetry.setRect(0, y, WIDTH, BTN_HEIGHT);
			y = btnRetry.bottom() + GAP;
		}
		btnCancel.setRect(0, y, WIDTH, BTN_HEIGHT);
		resize(WIDTH, (int)btnCancel.bottom());
	}

	private void refresh(){
		NetClient.State s = NetClient.state;
		boolean slow = s == NetClient.State.CONNECTING
				&& System.currentTimeMillis() - NetClient.connectingSince > ANSWER_AFTER;
		String text;
		switch (s){
			case CONNECTING: default:
				text = Messages.get(this, slow ? "unreachable_hint" : "connecting") + "\n\n" + diagnosis();
				break;
			case LOBBY:
				//first the host decides between a new game and a saved one
				if (!NetClient.hostNewGame){
					text = Messages.get(this, NetClient.hostContinues ? "host_continues" : "host_deciding");
					break;
				}
				text = Messages.get(this, "choose_class");
				if (!classChosen){
					//the same hero selection as on the host
					classChosen = true;
					HeroSelectScene.startOnlineClientSetup();
					ShatteredPixelDungeon.switchScene(HeroSelectScene.class);
				}
				break;
			case WAITING:
				text = Messages.get(this, "waiting");
				break;
			case FAILED:
				text = Messages.get(this, "failed");
				break;
			case REJECTED:
				switch (NetClient.rejectReason){
					case NetLink.REASON_VERSION: text = Messages.get(this, "rejected_version"); break;
					case NetLink.REASON_INVITE:  text = Messages.get(this, "rejected_invite"); break;
					case NetLink.REASON_LOCKED:  text = Messages.get(this, "rejected_locked"); break;
					case NetLink.REASON_UNREACHABLE: text = Messages.get(this, "unreachable"); break;
					default: text = Messages.get(this, "rejected"); break;
				}
				break;
		}
		boolean answerVisible = slow;
		boolean retryVisible = s == NetClient.State.FAILED || s == NetClient.State.REJECTED;
		if (!text.equals(shownText) || answerVisible != btnAnswer.visible || retryVisible != btnRetry.visible){
			shownText = text;
			status.text(text);
			btnAnswer.visible = answerVisible;
			btnRetry.visible = retryVisible;
			layoutButtons();
		}
		//the answer should contain the public address, which can take a moment to find
		btnAnswer.enable(answerVisible && (NetClient.answerReady()
				|| System.currentTimeMillis() - NetClient.connectingSince > ANSWER_AFTER * 2));
		btnRetry.enable(retryVisible);
	}

	@Override
	public synchronized void update() {
		super.update();
		refresh();
	}

	@Override
	public void onBackPressed() {
		NetClient.leave();
		super.onBackPressed();
	}
}
