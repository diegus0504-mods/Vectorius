/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.sodium;

import net.caffeinemc.mods.sodium.client.config.structure.EnumOption;
import net.caffeinemc.mods.sodium.client.gui.prompt.ScreenPromptable;
import net.caffeinemc.mods.sodium.client.util.Dim2i;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** 26.3: whoever draws is told where the mouse is. */
final class DropdownPrompt<E extends Enum<E>> extends Dropdown<E> {
	DropdownPrompt(ScreenPromptable screen, EnumOption<E> option, Dim2i control, int color) {
		super(screen, option, control, color);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
		draw(graphics, mouseX, mouseY);
	}
}
