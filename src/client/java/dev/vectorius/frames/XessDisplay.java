/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.frames;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanUtils;
import dev.vectorius.compat.Loader;
import dev.vectorius.latency.VendorPacer;
import dev.vectorius.upscale.OfficialLibrary;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.SharedLibrary;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VK11;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkImportSemaphoreWin32HandleInfoKHR;
import org.lwjgl.vulkan.VkPhysicalDeviceIDProperties;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties2;
import org.lwjgl.vulkan.VkSemaphoreCreateInfo;
import org.lwjgl.vulkan.VkSemaphoreTypeCreateInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.LongBuffer;
import java.util.ArrayDeque;

/**
 * Intel's frame generation. It only knows DirectX 12 and wants to show the frames itself, so the window belongs to a
 * swapchain of its own, and Vulkan leaves what it needs in textures both can use. The structures are written by hand, after
 * {@code xefg_swapchain.h}, {@code xefg_swapchain_d3d12.h} and {@code xell.h} of version 3.0.2 of the XeSS SDK.
 */
final class XessDisplay implements Display {
	private static final Logger LOG = LoggerFactory.getLogger("Vectorius");
	private static final int SLOTS = 3;
	private static final int BUFFERS = 3;

	private static final int INVERTED_DEPTH = 1;
	/** Of the picture without the interface and the one with it, it works out the interface, and puts it over the one it makes. */
	private static final int TAKE_INTERFACE_OUT = 4;
	private static final int HUDLESS = 0;
	private static final int DEPTH = 1;
	private static final int VELOCITY = 2;

	private static final int ONLY_GENERATED = 0;
	private static final int BLACK_IF_FAILED = 2;

	private static final int RGBA8 = 28;
	private static final int R32F = 41;
	private static final int RG16F = 34;
	private static final int ALLOW_TEARING = 2048;
	private static final int PRESENT_ALLOW_TEARING = 512;
	/** Warnings, or only errors for who plays. */
	private static final int LOGGED = Loader.isDevelopment() ? 2 : 3;

	private static Functions functions;

	private record Functions(long createContext, long setLogging, long setLatency, long init, long getSwapchain, long setEnabled, long compose, long tagResource, long tagConstants,
		long setPresent, long getStatus, long destroy, long createLatency, long setSleep, long sleep, long mark, long destroyLatency, long debug, long logger) {
		static Functions load() throws IOException {
			SharedLibrary latency = OfficialLibrary.XELL.load();
			SharedLibrary frames = OfficialLibrary.XESS_FRAMES.load();
			return new Functions(OfficialLibrary.function(frames, "xefgSwapChainD3D12CreateContext"), OfficialLibrary.function(frames, "xefgSwapChainSetLoggingCallback"),
				OfficialLibrary.function(frames, "xefgSwapChainSetLatencyReduction"), OfficialLibrary.function(frames, "xefgSwapChainD3D12InitFromSwapChainDesc"),
				OfficialLibrary.function(frames, "xefgSwapChainD3D12GetSwapChainPtr"), OfficialLibrary.function(frames, "xefgSwapChainSetEnabled"),
				OfficialLibrary.function(frames, "xefgSwapChainSetUiCompositionState"), OfficialLibrary.function(frames, "xefgSwapChainD3D12TagFrameResource"),
				OfficialLibrary.function(frames, "xefgSwapChainTagFrameConstants"), OfficialLibrary.function(frames, "xefgSwapChainSetPresentId"),
				OfficialLibrary.function(frames, "xefgSwapChainGetLastPresentStatus"), OfficialLibrary.function(frames, "xefgSwapChainDestroy"),
				OfficialLibrary.function(latency, "xellD3D12CreateContext"), OfficialLibrary.function(latency, "xellSetSleepMode"), OfficialLibrary.function(latency, "xellSleep"),
				OfficialLibrary.function(latency, "xellAddMarkerData"), OfficialLibrary.function(latency, "xellDestroyContext"), OfficialLibrary.function(frames, "xefgSwapChainEnableDebugFeature"), createLogger());
		}

		private static long createLogger() {
			try {
				return Linker.nativeLinker().upcallStub(MethodHandles.lookup().findStatic(XessDisplay.class, "log", MethodType.methodType(void.class, MemorySegment.class, int.class, MemorySegment.class)),
					FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS), Arena.global()).address();
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		}
	}

	private record Slot(SharedImage picture, SharedImage hudless, SharedImage depth, SharedImage velocity, long allocator) {
	}

	private final VulkanDevice vulkan;
	private final int width;
	private final int height;
	private final boolean vsync;
	private final DirectX directX;
	private final Slot[] slots = new Slot[SLOTS];
	private final long commands;
	/** Counts the frames Vulkan has drawn, and is a semaphore there. */
	private final long drawn;
	private final long drawnInVulkan;
	/** Counts the frames DirectX is done with. */
	private final long done;
	private final Latency latency;
	private long context;
	private long swapchain;
	/** Its number is also that of what is being drawn. Begins at 1. */
	private int frame = 1;
	private boolean enabled;
	private boolean hasInputs;
	private boolean recorded;
	private @Nullable Throwable failure;
	/** How to undo everything but the swapchain, the last first. */
	private final ArrayDeque<Runnable> made = new ArrayDeque<>();
	private long shown;
	private long lastFrame;
	private double usualFrame;

	XessDisplay(VulkanDevice vulkan, long window, int width, int height, boolean vsync, boolean onlyGenerated) throws IOException {
		if (functions == null) {
			functions = Functions.load();
		}
		this.vulkan = vulkan;
		this.width = width;
		this.height = height;
		this.vsync = vsync;
		try {
			directX = new DirectX(luid(vulkan.vkDevice()));
			made.push(directX::close);
			drawn = madeWith(directX.createSharedFence());
			drawnInVulkan = createSemaphore();
			made.push(() -> VK10.vkDestroySemaphore(vulkan.vkDevice(), drawnInVulkan, null));
			done = madeWith(directX.createSharedFence());
			for (int i = 0; i < SLOTS; i++) {
				slots[i] = new Slot(share(VK10.VK_FORMAT_R8G8B8A8_UNORM, RGBA8, width, height), share(VK10.VK_FORMAT_R8G8B8A8_UNORM, RGBA8, width, height),
					share(VK10.VK_FORMAT_R32_SFLOAT, R32F, small(width), small(height)), share(VK10.VK_FORMAT_R16G16_SFLOAT, RG16F, small(width), small(height)),
					madeWith(directX.createAllocator()));
			}
			commands = madeWith(directX.createCommands(slots[0].allocator));
			DirectX.check("Close", DirectX.call(commands, 9));
			latency = new Latency(directX.device);
		} catch (RuntimeException e) {
			made.forEach(Runnable::run);
			throw e;
		}
		try {
			createSwapchain(window);
			if (onlyGenerated) {
				check("hide the frames", DirectX.invoke(functions.debug, context, ONLY_GENERATED, 1, 0));
				check("hide the frames", DirectX.invoke(functions.debug, context, BLACK_IF_FAILED, 1, 0));
			}
		} catch (RuntimeException e) {
			stop();
			throw e;
		}
	}

	private long madeWith(long object) {
		made.push(() -> DirectX.release(object));
		return object;
	}

	private void createSwapchain(long window) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long made = stack.ncalloc(8, 1, 8);
			check("start", DirectX.invoke(functions.createContext, directX.device, made));
			context = MemoryUtil.memGetAddress(made);
			check("log", DirectX.invoke(functions.setLogging, context, LOGGED, functions.logger, 0));
			check("reduce latency", DirectX.invoke(functions.setLatency, context, latency.context));

			long description = stack.ncalloc(8, 1, 48);
			MemoryUtil.memPutInt(description, width);
			MemoryUtil.memPutInt(description + 4, height);
			MemoryUtil.memPutInt(description + 8, RGBA8);
			MemoryUtil.memPutInt(description + 16, 1);
			MemoryUtil.memPutInt(description + 24, 0x20);
			MemoryUtil.memPutInt(description + 28, BUFFERS);
			MemoryUtil.memPutInt(description + 36, 4);
			MemoryUtil.memPutInt(description + 40, 3);
			MemoryUtil.memPutInt(description + 44, ALLOW_TEARING);
			long options = stack.ncalloc(8, 1, 72);
			MemoryUtil.memPutInt(options + 8, INVERTED_DEPTH);
			MemoryUtil.memPutInt(options + 12, 1);
			MemoryUtil.memPutInt(options + 64, TAKE_INTERFACE_OUT);
			check("take the window", DirectX.invoke(functions.init, context, window, description, 0, directX.queue, directX.factory, options));
			check("give the swapchain", DirectX.invoke(functions.getSwapchain, context, DirectX.id(stack, DirectX.SWAPCHAIN), made));
			swapchain = MemoryUtil.memGetAddress(made);
			check("keep the interface", DirectX.invoke(functions.compose, context, 1));
			// Neither Alt+Enter nor anything else of its own.
			DirectX.call(directX.factory, 8, window, 3);
		}
	}

	private static long luid(VkDevice device) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkPhysicalDeviceIDProperties id = VkPhysicalDeviceIDProperties.calloc(stack).sType$Default();
			VK11.vkGetPhysicalDeviceProperties2(device.getPhysicalDevice(), VkPhysicalDeviceProperties2.calloc(stack).sType$Default().pNext(id));
			if (!id.deviceLUIDValid()) {
				throw new IllegalStateException("DirectX does not know this card");
			}
			return MemoryUtil.memGetLong(MemoryUtil.memAddress(id.deviceLUID()));
		}
	}

	private SharedImage share(int vulkanFormat, int directFormat, int width, int height) {
		SharedImage image = SharedImage.create(vulkan, directX, vulkanFormat, directFormat, width, height);
		made.push(() -> image.destroy(vulkan));
		return image;
	}

	/** Intel recommends vectors and depth of the size the game is drawn with: with more its network is slower, and no better. */
	private static int small(int size) {
		return Math.max(1, Math.round(size / 1.5F));
	}

	private long createSemaphore() {
		VkDevice device = vulkan.vkDevice();
		long handle = directX.share(drawn);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			LongBuffer made = stack.mallocLong(1);
			VulkanUtils.crashIfFailure(vulkan, VK10.vkCreateSemaphore(device, VkSemaphoreCreateInfo.calloc(stack).sType$Default()
				.pNext(VkSemaphoreTypeCreateInfo.calloc(stack).sType$Default().semaphoreType(VK12.VK_SEMAPHORE_TYPE_TIMELINE)), null, made), "Failed to create a semaphore");
			long semaphore = made.get(0);
			VkImportSemaphoreWin32HandleInfoKHR shared = VkImportSemaphoreWin32HandleInfoKHR.calloc(stack).sType$Default()
				.semaphore(semaphore).handleType(VK11.VK_EXTERNAL_SEMAPHORE_HANDLE_TYPE_D3D12_FENCE_BIT).handle(handle);
			// LWJGL itself would not allow one without a name.
			int result = JNI.callPPI(device.address(), shared.address(), device.getCapabilities().vkImportSemaphoreWin32HandleKHR);
			if (result < 0) {
				VK10.vkDestroySemaphore(device, semaphore, null);
			}
			VulkanUtils.crashIfFailure(vulkan, result, "Failed to import a fence of DirectX");
			return semaphore;
		} finally {
			DirectX.closeHandle(handle);
		}
	}

	/** Below zero are errors. */
	private static void check(String what, int result) {
		if (result < 0) {
			throw new IllegalStateException("XeSS could not " + what + ", error " + result);
		}
	}

	@SuppressWarnings("unused")
	private static void log(MemorySegment message, int level, MemorySegment user) {
		LOG.warn("XeSS: {}", MemoryUtil.memUTF8(message.address()));
	}

	/** It has to be the one of Intel. */
	VendorPacer latency() {
		return latency;
	}

	@Override
	public boolean isOutdated() {
		return false;
	}

	@Override
	public @Nullable Throwable failure() {
		return failure;
	}

	@Override
	public long shown() {
		return shown;
	}

	/** It does not say, but the frame has to wait until the one before it had its picture for as long. */
	@Override
	public double delay() {
		return enabled ? usualFrame / 2 : 0;
	}

	private Slot slot() {
		return slots[frame % SLOTS];
	}

	@Override
	public void waitForTurn() {
		if (frame > SLOTS) {
			DirectX.await(done, frame - SLOTS);
		}
	}

	/** Everything of the frame but its interface. */
	void take(RenderTarget main, FrameMotion motion) {
		try {
			takeAll(main, motion);
		} catch (RuntimeException e) {
			// The frame of the game can still be shown.
			failure = e;
		}
	}

	private void takeAll(RenderTarget main, FrameMotion motion) {
		waitForTurn();
		Slot slot = slot();
		GpuTextureView depth = motion.depth().view();
		GpuTextureView velocity = motion.velocity().view();
		VulkanCommandEncoder encoder = vulkan.createCommandEncoder();
		VkCommandBuffer buffer = encoder.allocateAndBeginTransientCommandBuffer();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VulkanCommandEncoder.memoryBarrier(buffer, stack);
		}
		slot.hudless.fill(vulkan, buffer, main.getColorTextureView());
		slot.depth.fill(vulkan, buffer, depth);
		slot.velocity.fill(vulkan, buffer, velocity);
		VulkanUtils.crashIfFailure(vulkan, VK10.vkEndCommandBuffer(buffer), "Failed to end the commands for XeSS");
		encoder.execute(buffer);
		tagCamera(motion);
		hasInputs = true;
	}

	private void tagCamera(FrameMotion motion) {
		Vector3f position = motion.position();
		Matrix4f view = motion.view().translate(-position.x, -position.y, -position.z);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long constants = stack.ncalloc(8, 1, 152);
			view.getToAddress(constants);
			motion.projection().getToAddress(constants + 64);
			// It wants pixels, and its pictures are not upside down.
			MemoryUtil.memPutFloat(constants + 136, small(width));
			MemoryUtil.memPutFloat(constants + 140, -small(height));
			MemoryUtil.memPutInt(constants + 144, motion.continues() ? 0 : 1);
			MemoryUtil.memPutFloat(constants + 148, motion.milliseconds());
			check("take the camera", DirectX.invoke(functions.tagConstants, context, frame, constants));
		}
	}

	private void tag(int type, SharedImage image) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long resource = stack.ncalloc(8, 1, 40);
			MemoryUtil.memPutInt(resource, type);
			MemoryUtil.memPutInt(resource + 16, image.width());
			MemoryUtil.memPutInt(resource + 20, image.height());
			MemoryUtil.memPutAddress(resource + 24, image.texture());
			check("take a picture", DirectX.invoke(functions.tagResource, context, 0, frame, resource));
		}
	}

	@Override
	public void record(VulkanCommandEncoder encoder, @Nullable GpuTextureView middle, GpuTextureView real) {
		waitForTurn();
		VkCommandBuffer buffer = encoder.allocateAndBeginTransientCommandBuffer();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VulkanCommandEncoder.memoryBarrier(buffer, stack);
		}
		slot().picture.fill(vulkan, buffer, real);
		VulkanUtils.crashIfFailure(vulkan, VK10.vkEndCommandBuffer(buffer), "Failed to end the commands for XeSS");
		encoder.execute(buffer);
		encoder.signalSemaphore(drawnInVulkan, frame, VK10.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT);
		recorded = true;
	}

	@Override
	public void hand() {
		if (!recorded) {
			return;
		}
		recorded = false;
		try {
			present();
		} catch (RuntimeException e) {
			failure = e;
		}
		hasInputs = false;
		frame++;
	}

	private void present() {
		// It counts on having been asked when to begin the frame, and while loading the game draws some without reading the mouse.
		boolean wanted = hasInputs && latency.waited == frame;
		if (enabled != wanted) {
			enabled = wanted;
			check("change", DirectX.invoke(functions.setEnabled, context, enabled ? 1 : 0));
		}
		Slot slot = slot();
		directX.waitFor(drawn, frame);
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long buffer = stack.ncalloc(8, 1, 8);
			DirectX.check("Reset", DirectX.call(slot.allocator, 8));
			DirectX.check("Reset", DirectX.call(commands, 10, slot.allocator, 0));
			DirectX.check("GetBuffer", DirectX.call(swapchain, 9, DirectX.call(swapchain, 36), DirectX.id(stack, DirectX.RESOURCE), buffer));
			long target = MemoryUtil.memGetAddress(buffer);
			try {
				DirectX.copyToScreen(commands, slot.picture.texture(), target);
				directX.execute(commands);
			} finally {
				DirectX.release(target);
			}
			if (enabled) {
				tag(HUDLESS, slot.hudless);
				tag(DEPTH, slot.depth);
				tag(VELOCITY, slot.velocity);
			}
			latency.mark(Latency.SUBMIT_END);
			latency.mark(Latency.PRESENT_START);
			check("number the frame", DirectX.invoke(functions.setPresent, context, frame));
			DirectX.check("Present", vsync ? DirectX.call(swapchain, 8, 1, 0) : DirectX.call(swapchain, 8, 0, PRESENT_ALLOW_TEARING));
			latency.mark(Latency.PRESENT_END);
			directX.signal(done, frame);
			long status = stack.ncalloc(4, 1, 12);
			DirectX.invoke(functions.getStatus, context, status);
			shown += MemoryUtil.memGetInt(status);
		}
		if (directX.checker != null) {
			directX.checker.read();
		}
		long now = System.nanoTime();
		double took = Math.min((now - lastFrame) / 1e6, 100);
		usualFrame += (took - usualFrame) * 0.05;
		lastFrame = now;
	}

	@Override
	public boolean stop() {
		try {
			directX.signal(done, Integer.MAX_VALUE);
			DirectX.await(done, Integer.MAX_VALUE);
		} catch (RuntimeException e) {
			LOG.warn("The card does not answer", e);
		}
		DirectX.release(swapchain);
		if (context != 0) {
			int result = DirectX.invoke(functions.destroy, context);
			if (result < 0) {
				// It still uses everything, so it cannot be taken away.
				LOG.error("XeSS did not let go of the window, error {}", result);
				return false;
			}
		}
		latency.close();
		// The game may still give the card something for them.
		vulkan.createCommandEncoder().queueForDestroy(() -> made.forEach(Runnable::run));
		return true;
	}

	/** Xe Low Latency. The frames have the numbers they are shown with. */
	private final class Latency implements VendorPacer {
		private static final int SIMULATION_START = 0;
		private static final int SIMULATION_END = 1;
		private static final int SUBMIT_START = 2;
		private static final int SUBMIT_END = 3;
		private static final int PRESENT_START = 4;
		private static final int PRESENT_END = 5;
		private static final int INPUT_SAMPLE = 6;

		private long context;
		/** It may only be told about a frame after it waited for it, and only once: the game may read the mouse and draw nothing. */
		private int waited;

		Latency(long device) {
			try (MemoryStack stack = MemoryStack.stackPush()) {
				long made = stack.ncalloc(8, 1, 8);
				check("reduce latency", DirectX.invoke(functions.createLatency, device, made));
				context = MemoryUtil.memGetAddress(made);
				long mode = stack.ncalloc(4, 1, 8);
				MemoryUtil.memPutInt(mode + 4, 1);
				int result = DirectX.invoke(functions.setSleep, context, mode);
				if (result < 0) {
					close();
				}
				check("reduce latency", result);
			}
		}

		private void mark(int marker) {
			if (context != 0 && waited == frame) {
				DirectX.invoke(functions.mark, context, frame, marker);
			}
		}

		@Override
		public void beforeInput(long ignored) {
			if (context != 0 && waited != frame) {
				waited = frame;
				DirectX.invoke(functions.sleep, context, frame);
				mark(SIMULATION_START);
				mark(INPUT_SAMPLE);
			}
		}

		@Override
		public void beforeRendering(long ignored) {
			mark(SIMULATION_END);
			mark(SUBMIT_START);
		}

		/** What comes after is only known here, between giving DirectX its part and showing it. */
		@Override
		public void beforePresent(long ignored) {
		}

		@Override
		public void stop() {
		}

		void close() {
			if (context != 0) {
				DirectX.invoke(functions.destroyLatency, context);
				context = 0;
			}
		}
	}
}
