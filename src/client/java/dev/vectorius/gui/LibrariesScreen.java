/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.gui;

import com.mojang.blaze3d.Blaze3D;
import dev.vectorius.Vectorius;
import dev.vectorius.upscale.OfficialLibrary;
import dev.vectorius.upscale.Scalers;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Util;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.util.EnumMap;
import java.util.Map;

/** The files of AMD, Intel and NVIDIA: which are in place, and how to get the rest. */
public final class LibrariesScreen extends OptionsSubScreen {
	private static final String KEY = "options.vectorius.libraries";

	private final Map<OfficialLibrary, Button> downloads = new EnumMap<>(OfficialLibrary.class);

	public LibrariesScreen(Screen last, Options options) {
		super(last, options, Component.translatable(KEY));
	}

	@Override
	protected void addOptions() {
		for (OfficialLibrary library : OfficialLibrary.values()) {
			String name = library.name().toLowerCase(java.util.Locale.ROOT);
			list.addHeader(Component.translatable(KEY + "." + name));
			Button download = Button.builder(Component.empty(), button -> ask(library))
				.tooltip(Tooltip.create(Component.translatable(KEY + ".tooltip", library.file(), library.version()))).build();
			Button manual = Button.builder(Component.translatable(KEY + ".manual"), button -> minecraft.gui.setScreen(new Guide(this, library))).build();
			downloads.put(library, download);
			list.addSmall(download, manual);
		}
		update();
	}

	@Override
	public void tick() {
		super.tick();
		update();
	}

	private void update() {
		downloads.forEach((library, button) -> {
			button.setMessage(state(library));
			button.active = Scalers.canUse(library) && !library.isDownloading() && !library.isReady();
		});
	}

	/** What there is to say of a file, in the words of a button. */
	static Component state(OfficialLibrary library) {
		if (library.isDownloading()) {
			return Component.translatable(KEY + ".downloading", library.percent());
		}
		if (library.isReady()) {
			return Component.translatable(KEY + ".ready").withStyle(ChatFormatting.GREEN);
		}
		if (!Scalers.canUse(library)) {
			return Component.translatable(KEY + ".useless");
		}
		if (library.failure() != null) {
			return Component.translatable(KEY + ".failed").withStyle(ChatFormatting.RED);
		}
		return Component.translatable(library.isPresent() ? KEY + ".wrong" : KEY + ".download", library.megabytes());
	}

	/** Nothing is downloaded before the player has seen from where. */
	private void ask(OfficialLibrary library) {
		MutableComponent message = Component.translatable(KEY + ".ask", library.file(), library.megabytes(), library.maker(), library.download().toString(),
			OfficialLibrary.directory().toString(), library.license().toString());
		if (library.failure() != null) {
			message.append("\n\n").append(Component.translatable(KEY + ".why", library.failure()).withStyle(ChatFormatting.RED));
		}
		minecraft.gui.setScreen(new ConfirmScreen(yes -> {
			if (yes) {
				download(library);
			}
			minecraft.gui.setScreen(this);
		}, Component.translatable(KEY + ".title", library.maker()), message, Component.translatable(KEY + ".accept"), CommonComponents.GUI_CANCEL));
	}

	private void download(OfficialLibrary library) {
		Util.ioPool().execute(() -> {
			if (library.downloadNow()) {
				minecraft.execute(() -> {
					Vectorius.upscaler().settingsChanged();
					Vectorius.frames().startOver();
				});
			}
		});
	}

	/** For who would rather do it by hand. */
	private static final class Guide extends ConfirmScreen {
		private final OfficialLibrary library;

		Guide(Screen last, OfficialLibrary library) {
			super(ignored -> Minecraft.getInstance().gui.setScreen(last), Component.translatable(KEY + ".manual.title", library.maker()), Component.translatable(KEY + ".manual.steps", library.file(),
				library.maker(), library.version(), OfficialLibrary.directory().toString(), library.sha256()));
			this.library = library;
		}

		@Override
		protected void addButtons(LinearLayout buttons) {
			buttons.addChild(Button.builder(Component.translatable(KEY + ".manual.page"), ConfirmLinkScreen.confirmLink(this, library.page())).width(120).build());
			buttons.addChild(Button.builder(Component.translatable(KEY + ".manual.folder"), button -> openFolder()).width(120).build());
			buttons.addChild(Button.builder(CommonComponents.GUI_BACK, button -> callback.accept(false)).width(80).build());
		}

		private static void openFolder() {
			try {
				Files.createDirectories(OfficialLibrary.directory());
				Blaze3D.openPath(OfficialLibrary.directory());
			} catch (IOException e) {
				LoggerFactory.getLogger("Vectorius").warn("Could not open the folder", e);
			}
		}
	}
}
