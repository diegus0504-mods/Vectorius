/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.iris;

import dev.vectorius.compat.Loader;
import net.irisshaders.iris.api.v0.IrisApi;

public final class IrisShadows {
	private static final boolean PRESENT = Loader.isLoaded("iris");

	private IrisShadows() {
	}

	public static boolean isRendering() {
		return PRESENT && Lookup.isRendering();
	}

	private static final class Lookup {
		static boolean isRendering() {
			return IrisApi.getInstance().isRenderingShadowPass();
		}
	}
}
