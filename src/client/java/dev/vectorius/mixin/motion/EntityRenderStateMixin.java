/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.motion;

import dev.vectorius.motion.EntityIdentity;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(EntityRenderState.class)
abstract class EntityRenderStateMixin implements EntityIdentity {
	@Unique
	private Object vectorius$owner;

	@Override
	public void vectorius$setOwner(Object owner) {
		vectorius$owner = owner;
	}

	@Override
	public Object vectorius$owner() {
		return vectorius$owner;
	}
}
