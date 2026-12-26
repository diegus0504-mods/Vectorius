/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.iris;

import net.irisshaders.iris.shaderpack.option.values.OptionValues;

/** Options of a pack as the player chose them, without what is off because of the upscaler. */
public interface ChosenOptions {
	OptionValues vectorius$chosen();
}
