/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.latency;

/** That forgets the past little by little. */
final class Average {
	private final double alpha;
	private double sum;
	private double weight;

	/** @param fullWeight whether it starts at 0, instead of with the first value */
	Average(double alpha, boolean fullWeight) {
		this.alpha = alpha;
		weight = fullWeight ? 1 : 0;
	}

	void update(double value) {
		sum = (1 - alpha) * sum + alpha * value;
		weight = (1 - alpha) * weight + alpha;
	}

	double get() {
		return weight == 0 ? 0 : sum / weight;
	}
}
