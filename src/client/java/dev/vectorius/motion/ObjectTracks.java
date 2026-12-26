/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.motion;

import java.util.ArrayList;
import java.util.List;

/** The tracks of one mob or block. A submission is found again by its place among those of the same feature. */
final class ObjectTracks {
	static final class Submission {
		private final List<Track> draws = new ArrayList<>(1);

		Track draw(int index) {
			while (draws.size() <= index) {
				draws.add(new Track());
			}
			return draws.get(index);
		}
	}

	private static final class Feature {
		final Object type;
		final List<Submission> submissions = new ArrayList<>(2);
		int used;

		Feature(Object type) {
			this.type = type;
		}
	}

	private final List<Feature> features = new ArrayList<>(2);
	int frame = -1;

	void begin(int frame) {
		if (this.frame != frame) {
			this.frame = frame;
			for (int i = 0; i < features.size(); i++) {
				features.get(i).used = 0;
			}
		}
	}

	Submission next(Object type) {
		Feature feature = null;
		for (int i = 0; i < features.size() && feature == null; i++) {
			if (features.get(i).type == type) {
				feature = features.get(i);
			}
		}
		if (feature == null) {
			feature = new Feature(type);
			features.add(feature);
		}
		if (feature.used == feature.submissions.size()) {
			feature.submissions.add(new Submission());
		}
		return feature.submissions.get(feature.used++);
	}
}
