/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.sodium;

import net.caffeinemc.mods.sodium.client.config.structure.EnumOption;
import net.caffeinemc.mods.sodium.client.gui.Colors;
import net.caffeinemc.mods.sodium.client.gui.prompt.ScreenPrompt;
import net.caffeinemc.mods.sodium.client.gui.prompt.ScreenPromptable;
import net.caffeinemc.mods.sodium.client.util.Dim2i;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.stream.Stream;

/**
 * All the values of one of our options at once. Sodium only knows how to go on to the next one, but its screen can show
 * a prompt over everything else, which gets the mouse and the keyboard while it is there. This is one of those.
 */
public abstract class Dropdown<E extends Enum<E>> extends ScreenPrompt {
	private static final int ROW = 16;
	private static final int PADDING = 6;
	private static final int BACKGROUND = 0xFF141414;
	private static final int ABOUT_WIDTH = 200;
	private static final int LEAST_ABOUT_WIDTH = 80;

	private final ScreenPromptable screen;
	private final EnumOption<E> option;
	private final List<E> values;
	private final int color;
	private final int x;
	private final int y;
	private final int width;
	private int picked;
	private int lastMouseX = -1;
	private int lastMouseY = -1;

	protected Dropdown(ScreenPromptable screen, EnumOption<E> option, Dim2i control, int color) {
		super(screen, List.of(), 0, 0, null);
		this.screen = screen;
		this.option = option;
		this.color = color;
		values = Stream.of(option.getEnumClass().getEnumConstants()).filter(value -> option.isValueAllowed(value) && SodiumMenu.offers(value)).toList();
		picked = values.indexOf(option.getValidatedValue());
		Font font = Minecraft.getInstance().font;
		width = values.stream().mapToInt(value -> font.width(option.getElementName(value))).max().orElse(0) + 2 * PADDING;
		x = control.getLimitX() - width;
		int height = values.size() * ROW;
		int bottom = Minecraft.getInstance().getWindow().getGuiScaledHeight();
		// Below, or above if it does not fit, and over the option itself if it fits nowhere.
		int above = control.y() - height;
		y = control.getLimitY() + height <= bottom ? control.getLimitY() : above >= 0 ? above : Math.max(0, bottom - height);
	}

	/** Returns whether there is one now instead of what Sodium does. */
	public static <E extends Enum<E>> boolean open(EnumOption<E> option, Dim2i control, int color) {
		if (!SodiumMenu.isOurs(option) || !(Minecraft.getInstance().gui.screen() instanceof ScreenPromptable screen)) {
			return false;
		}
		click();
		screen.setPrompt(new DropdownPrompt<>(screen, option, control, color));
		return true;
	}

	private static void click() {
		AbstractWidget.playButtonClickSound(Minecraft.getInstance().getSoundManager());
	}

	protected final void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		// The keyboard goes on from where the mouse was, until it moves again.
		int under = at(mouseX, mouseY);
		if (under >= 0 && (mouseX != lastMouseX || mouseY != lastMouseY)) {
			picked = under;
		}
		lastMouseX = mouseX;
		lastMouseY = mouseY;

		Font font = Minecraft.getInstance().font;
		graphics.fill(x, y, x + width, y + values.size() * ROW, BACKGROUND);
		for (int i = 0; i < values.size(); i++) {
			int top = y + i * ROW;
			boolean current = values.get(i) == option.getValidatedValue();
			if (i == picked) {
				graphics.fill(x, top, x + width, top + ROW, Colors.BACKGROUND_HIGHLIGHT | 0x30000000);
			}
			if (current) {
				graphics.fill(x, top, x + 2, top + ROW, color);
			}
			graphics.text(font, option.getElementName(values.get(i)), x + PADDING, top + 4, current ? color : Colors.FOREGROUND);
		}
		graphics.outline(x - 1, y - 1, width + 2, values.size() * ROW + 2, color);

		Component about = picked < 0 ? null : SodiumMenu.about(values.get(picked));
		// Beside the list, never over it.
		int room = graphics.guiWidth() - (x + width) - 14;
		if (about != null && room >= LEAST_ABOUT_WIDTH) {
			graphics.setTooltipForNextFrame(font, font.split(about, Math.min(room, ABOUT_WIDTH)), x + width - 6, y + picked * ROW + 14);
		}
	}

	private int at(double mouseX, double mouseY) {
		return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + values.size() * ROW ? (int) (mouseY - y) / ROW : -1;
	}

	private void choose(int index) {
		click();
		option.modifyValue(values.get(index));
		close();
	}

	private void close() {
		screen.setPrompt(null);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
		int index = at(event.x(), event.y());
		if (index >= 0) {
			choose(index);
		} else {
			close();
		}
		return true;
	}

	/** Nothing else on the screen gets a key while it is open. */
	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isEscape()) {
			close();
		} else if (event.isUp() || event.isDown()) {
			picked = Math.floorMod(picked < 0 ? 0 : picked + (event.isDown() ? 1 : -1), values.size());
		} else if (event.isSelection() && picked >= 0) {
			choose(picked);
		}
		return true;
	}

	/** Called when the window gets another size: the option is somewhere else then. */
	@Override
	public void init() {
		close();
	}

	@Override
	public List<net.caffeinemc.mods.sodium.client.gui.widgets.AbstractWidget> getWidgets() {
		return List.of();
	}
}
