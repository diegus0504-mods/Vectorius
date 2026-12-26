/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.core;

import org.joml.Matrix4fc;

/** The camera one frame was drawn with. {@code viewProjection} is relative to the camera position. */
public record CameraFrame(Matrix4fc viewProjection, double x, double y, double z, int width, int height) {
}
