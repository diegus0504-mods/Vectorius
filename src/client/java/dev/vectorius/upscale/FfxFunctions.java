/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.upscale;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VK;
import org.lwjgl.vulkan.VK10;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;

/**
 * The functions of Vulkan as AMD's libraries get them. They destroy the views of an image four dispatches after using them. Making a
 * picture takes two, so the card may not have begun with them by then: here they live until the game knows it is done.
 */
final class FfxFunctions {
	/** For vkGetDeviceProcAddr. */
	static final long GET;
	private static final long DESTROY_VIEW;
	private static final long REAL_GET = VK.getFunctionProvider().getFunctionAddress("vkGetDeviceProcAddr");
	private static long realDestroyView;
	private static @Nullable List<Long> unwanted;

	static {
		try {
			MethodHandles.Lookup lookup = MethodHandles.lookup();
			FunctionDescriptor get = FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG);
			FunctionDescriptor destroy = FunctionDescriptor.ofVoid(ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG);
			DESTROY_VIEW = address(lookup.findStatic(FfxFunctions.class, "destroyView", destroy.toMethodType()), destroy);
			GET = address(lookup.findStatic(FfxFunctions.class, "get", get.toMethodType()), get);
		} catch (ReflectiveOperationException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	private FfxFunctions() {
	}

	private static long address(MethodHandle method, FunctionDescriptor type) {
		return Linker.nativeLinker().upcallStub(method, type, Arena.global()).address();
	}

	@SuppressWarnings("unused")
	private static long get(long device, long name) {
		long function = JNI.callPPP(device, name, REAL_GET);
		if (function != 0 && MemoryUtil.memASCII(name).equals("vkDestroyImageView")) {
			realDestroyView = function;
			return DESTROY_VIEW;
		}
		return function;
	}

	@SuppressWarnings("unused")
	private static void destroyView(long device, long view, long allocator) {
		if (unwanted != null && RenderSystem.isOnRenderThread()) {
			unwanted.add(view);
		} else {
			JNI.callPJPV(device, view, allocator, realDestroyView);
		}
	}

	/** Whatever it gives up while recording commands is destroyed once they, and all before them, are done. */
	static void recording(VulkanDevice device, Runnable dispatch) {
		List<Long> views = unwanted = new ArrayList<>();
		try {
			dispatch.run();
		} finally {
			unwanted = null;
			if (!views.isEmpty()) {
				device.createCommandEncoder().queueForDestroy(() -> views.forEach(view -> VK10.vkDestroyImageView(device.vkDevice(), view, null)));
			}
		}
	}
}
