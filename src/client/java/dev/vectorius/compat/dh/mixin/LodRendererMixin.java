/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.dh.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.seibel.distanthorizons.api.interfaces.render.IDhApiRenderableBoxGroup;
import com.seibel.distanthorizons.api.interfaces.render.renderDef.IDhApiGenericRenderer;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiRenderParam;
import com.seibel.distanthorizons.core.render.renderer.LodRenderer;
import dev.vectorius.compat.dh.LodClouds;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = LodRenderer.class, remap = false)
abstract class LodRendererMixin {
	@WrapOperation(method = "renderGenericObjects", at = @At(value = "INVOKE",
		target = "Lcom/seibel/distanthorizons/api/interfaces/render/renderDef/IDhApiGenericRenderer;render(Lcom/seibel/distanthorizons/api/methods/events/sharedParameterObjects/DhApiRenderParam;Lcom/seibel/distanthorizons/api/interfaces/render/IDhApiRenderableBoxGroup;)V"))
	private void vectorius$rememberClouds(IDhApiGenericRenderer renderer, DhApiRenderParam param, IDhApiRenderableBoxGroup boxes, Operation<Void> original) {
		if ("Clouds".equals(boxes.getResourceLocationPath())) {
			var origin = boxes.getOriginBlockPos();
			LodClouds.current().draw(boxes.getId(), origin.x, origin.y, origin.z);
		}
		original.call(renderer, param, boxes);
	}
}
