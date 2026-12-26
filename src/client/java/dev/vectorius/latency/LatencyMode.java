/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.latency;

/** Ways of not reading the mouse earlier than the card needs it. */
public enum LatencyMode {
	OFF, AUTO, BUILT_IN, ANTI_LAG, REFLEX, LATENCYFLEX, LATENCYFLEX2
}
