/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.motion;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.vectorius.Vectorius;
import dev.vectorius.motion.MotionTracker;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/** Builds tracked submissions one at a time, so it is known which vertices belong to which object. */
@Mixin(RenderTypeFeatureRenderer.class)
abstract class RenderTypeFeatureRendererMixin {
	@WrapOperation(method = "prepareGroup", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/feature/RenderTypeFeatureRenderer;buildGroup"))
	private void vectorius$buildOneByOne(RenderTypeFeatureRenderer<?> self, FeatureFrameContext context, List<?> submits, Operation<Void> original) {
		MotionTracker motion = Vectorius.activeMotion();
		if (!motion.isTracking()) {
			original.call(self, context, submits);
			return;
		}
		int untracked = 0;
		for (int i = 0; i < submits.size(); i++) {
			if (!motion.isKnown(submits.get(i))) {
				continue;
			}
			if (untracked < i) {
				original.call(self, context, submits.subList(untracked, i));
			}
			motion.beginBuild(submits.get(i));
			original.call(self, context, submits.subList(i, i + 1));
			motion.endBuild(context.stagedVertexBuffer());
			untracked = i + 1;
		}
		if (untracked < submits.size()) {
			original.call(self, context, submits.subList(untracked, submits.size()));
		}
	}
}
