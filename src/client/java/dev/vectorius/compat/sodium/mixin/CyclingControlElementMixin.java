/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.sodium.mixin;

import dev.vectorius.compat.sodium.Dropdown;
import net.caffeinemc.mods.sodium.client.config.structure.EnumOption;
import net.caffeinemc.mods.sodium.client.gui.ColorTheme;
import net.caffeinemc.mods.sodium.client.gui.options.control.AbstractOptionList;
import net.caffeinemc.mods.sodium.client.gui.options.control.StatefulControlElement;
import net.caffeinemc.mods.sodium.client.util.Dim2i;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A list to choose from for our own options. With shift they still go to the one before, and without this to the next one. */
@Mixin(targets = "net.caffeinemc.mods.sodium.client.gui.options.control.CyclingControl$CyclingControlElement")
abstract class CyclingControlElementMixin extends StatefulControlElement {
	private CyclingControlElementMixin(AbstractOptionList list, Dim2i dim, ColorTheme theme) {
		super(list, dim, theme);
	}

	@Inject(method = "cycleControl", at = @At("HEAD"), cancellable = true, require = 0)
	private void vectorius$list(boolean backwards, CallbackInfo info) {
		if (!backwards && getOption() instanceof EnumOption<?> option && Dropdown.open(option, new Dim2i(getX(), getY(), getWidth(), getHeight()), theme.theme)) {
			info.cancel();
		}
	}
}
