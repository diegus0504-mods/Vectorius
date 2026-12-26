/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.vectorius.Vectorius;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.OptionsRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
	@Shadow
	@Final
	private Minecraft minecraft;

	@Shadow
	@Final
	private GameRenderState gameRenderState;

	@Shadow
	@Final
	private RenderTarget mainRenderTarget;

	@Shadow
	@Final
	private RenderTarget hud3DTarget;

	@Shadow
	@Final
	private Projection hudProjection;

	@ModifyArg(method = "renderLevel", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"))
	private Matrix4f vectorius$captureProjection(Matrix4f projection) {
		Vectorius.renderer().captureProjection(projection);
		Vectorius.upscaler().moveProjection(projection);
		return projection;
	}

	@Inject(method = "close", at = @At("HEAD"))
	private void vectorius$close(CallbackInfo ci) {
		Vectorius.upscaler().close();
		Vectorius.frames().close();
		Vectorius.renderer().close();
		Vectorius.latency().close();
	}

	@Inject(method = "renderLevel", at = @At("HEAD"))
	private void vectorius$beginLevel(CallbackInfo ci) {
		Vectorius.upscaler().beginLevel(mainRenderTarget, minecraft.levelRenderer, Vectorius.renderer(), gameRenderState.levelRenderState.cameraRenderState.isPanoramicMode);
	}

	@Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;render3dHud"))
	private void vectorius$afterLevel(CallbackInfo ci) {
		CameraRenderState camera = gameRenderState.levelRenderState.cameraRenderState;
		Vectorius.renderer().afterLevel(camera, mainRenderTarget);
		Vectorius.upscaler().endLevel(mainRenderTarget, Vectorius.renderer(), camera.depthFar);
		Vectorius.frames().afterLevel(mainRenderTarget, camera.depthFar);
	}

	@Inject(method = "render3dHud", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
		target = "Lnet/minecraft/client/renderer/GameRenderer;renderItemInHand"))
	private void vectorius$afterHand(CameraRenderState camera, PlayerRenderState player, OptionsRenderState options,
		boolean separateDepth, CallbackInfo ci) {
		Vectorius.handMotion().stop();
		Vectorius.renderer().afterHand(hudProjection.getMatrix(new Matrix4f()), camera,
			(separateDepth ? hud3DTarget : mainRenderTarget).getDepthTextureView(), mainRenderTarget);
	}

	@Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V"))
	private void vectorius$beforeInterface(CallbackInfo ci) {
		Vectorius.frames().beforeInterface(mainRenderTarget);
	}

	@Inject(method = "setLevel", at = @At("HEAD"))
	private void vectorius$resetHistory(ClientLevel level, CallbackInfo ci) {
		Vectorius.renderer().reset();
		Vectorius.motion().reset();
		Vectorius.handMotion().reset();
	}
}
