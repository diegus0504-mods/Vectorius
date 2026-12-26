/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.sodium.mixin;

import dev.vectorius.compat.sodium.SodiumMenu;
import net.caffeinemc.mods.sodium.client.config.structure.Option;
import net.caffeinemc.mods.sodium.client.config.structure.StatefulOption;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The API of Sodium only tells what is applied, and options that depend on each other must not go in circles. Without this they work, but do not move together. */
@Mixin(StatefulOption.class)
abstract class StatefulOptionMixin {
	@Inject(method = "modifyValue", at = @At("RETURN"), require = 0)
	private void vectorius$changed(Object value, CallbackInfo info) {
		SodiumMenu.changed((Option) (Object) this, value);
	}
}
