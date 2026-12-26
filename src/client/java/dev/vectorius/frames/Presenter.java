/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.frames;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture;
import com.mojang.renderpearl.backend.vulkan.VulkanQueue;
import dev.vectorius.latency.Sleeper;
import org.jspecify.annotations.Nullable;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.vma.Vma;
import org.lwjgl.util.vma.VmaAllocationCreateInfo;
import org.lwjgl.vulkan.KHRSurface;
import org.lwjgl.vulkan.KHRSwapchain;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkCommandBufferAllocateInfo;
import org.lwjgl.vulkan.VkCommandBufferBeginInfo;
import org.lwjgl.vulkan.VkCommandPoolCreateInfo;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkImageBlit;
import org.lwjgl.vulkan.VkImageCopy;
import org.lwjgl.vulkan.VkImageCreateInfo;
import org.lwjgl.vulkan.VkImageMemoryBarrier;
import org.lwjgl.vulkan.VkPresentInfoKHR;
import org.lwjgl.vulkan.VkSemaphoreCreateInfo;
import org.lwjgl.vulkan.VkSemaphoreTypeCreateInfo;
import org.lwjgl.vulkan.VkSemaphoreWaitInfo;
import org.lwjgl.vulkan.VkSubmitInfo;
import org.lwjgl.vulkan.VkTimelineSemaphoreSubmitInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Shows the pictures from a thread of its own, each at its time. The game leaves them in images that belong to this, and
 * goes on with the next frame. From there to the screen they go through another queue of the card, as in that of the game they
 * would wait until the next frame is drawn.
 */
final class Presenter implements Display {
	private static final Logger LOG = LoggerFactory.getLogger("Vectorius");
	/** Nobody may wait for the whole card while this gives it something. */
	static final Object QUEUE = new Object();
	private static final int SLOTS = 3;
	private static final int COLOR = VK10.VK_IMAGE_ASPECT_COLOR_BIT;
	private static final long SECOND = 1_000_000_000L;
	/** Nothing the game waits for here takes this long unless something is wrong. */
	private static final long LONGEST_WAIT = 200_000_000L;
	private static final long LONGEST_STOP = 3000;
	private static final long LONGEST_SILENCE = 30_000;
	private static final int UNFINISHED = -1;

	/** What the window has now. */
	record Surface(VulkanDevice device, long surface, long swapchain, long[] images, int format, int width, int height, boolean vsync, long refreshNanos) {
	}

	private record Image(long image, long memory) {
	}

	private record Slot(Image middle, Image real) {
	}

	private record Waiting(int slot, long value, boolean hasMiddle, int width, int height) {
	}

	/** @param time when the card was done with it */
	private record Ready(Waiting frame, long time) {
	}

	private static final class VulkanException extends RuntimeException {
		private final int result;

		VulkanException(String what, int result) {
			super(what + " failed, error " + result);
			this.result = result;
		}
	}

	private final Surface surface;
	private final VkDevice device;
	private final VulkanQueue queue;
	private final Slot[] slots = new Slot[SLOTS];
	/** Counts the frames the card has finished. */
	private final long ready;
	/** Counts the pictures copied to the screen. */
	private final long copied;
	private long copies;
	/** The image of the screen that is next, and which of the semaphores says when it is there. */
	private int held = UNFINISHED;
	private int turn;
	private final long[] acquired;
	private final long[] presentable;
	private final long pool;
	private final VkCommandBuffer[] commands;
	private final long[] commandCopy;
	private final long[] slotCopy = new long[SLOTS];

	private final Thread watcher = new Thread(() -> run(this::watch), "Vectorius finished frames");
	private final Thread thread = new Thread(() -> run(this::showNext), "Vectorius frames");
	private final ArrayDeque<Waiting> drawing = new ArrayDeque<>();
	private final ArrayDeque<Ready> waiting = new ArrayDeque<>();
	private final Pacing pacing = new Pacing();
	private final Sleeper sleeper = new Sleeper();
	/** Frames given and frames shown. */
	private long given;
	private long done;
	private volatile boolean stopping;
	private volatile boolean outdated;
	private volatile @Nullable Throwable failure;
	private @Nullable Waiting next;
	private final AtomicLong shown = new AtomicLong();
	/** The usual time from when the card is done with a frame until it is shown. */
	private volatile double delay;
	/** How long the game should wait before a frame, in nanoseconds. */
	private volatile long hold;
	private final Sleeper gameSleeper = new Sleeper();
	volatile FrameGeneration.@Nullable Listener listener;

	/** Whether this card can show pictures from another queue than the one the game draws with. */
	static boolean isSupported(VulkanDevice device, long surface) {
		VulkanQueue queue = device.computeQueue();
		if (queue.vkQueue().address() == device.graphicsQueue().vkQueue().address()) {
			return false;
		}
		try (MemoryStack stack = MemoryStack.stackPush()) {
			IntBuffer supported = stack.callocInt(1);
			int result = KHRSurface.vkGetPhysicalDeviceSurfaceSupportKHR(device.vkDevice().getPhysicalDevice(), queue.queueFamilyIndex(), surface, supported);
			return result == VK10.VK_SUCCESS && supported.get(0) != 0;
		}
	}

	Presenter(Surface surface) {
		this.surface = surface;
		device = surface.device.vkDevice();
		queue = surface.device.computeQueue();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			for (int i = 0; i < SLOTS; i++) {
				slots[i] = new Slot(createImage(stack), createImage(stack));
			}
			ready = createSemaphore(stack, true);
			copied = createSemaphore(stack, true);
			acquired = new long[surface.images.length + 1];
			for (int i = 0; i < acquired.length; i++) {
				acquired[i] = createSemaphore(stack, false);
			}
			presentable = new long[surface.images.length];
			for (int i = 0; i < presentable.length; i++) {
				presentable[i] = createSemaphore(stack, false);
			}
			LongBuffer made = stack.mallocLong(1);
			check("vkCreateCommandPool", VK10.vkCreateCommandPool(device, VkCommandPoolCreateInfo.calloc(stack).sType$Default()
				.flags(VK10.VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT).queueFamilyIndex(queue.queueFamilyIndex()), null, made));
			pool = made.get(0);
			commands = new VkCommandBuffer[acquired.length];
			commandCopy = new long[commands.length];
			PointerBuffer buffers = stack.mallocPointer(commands.length);
			check("vkAllocateCommandBuffers", VK10.vkAllocateCommandBuffers(device, VkCommandBufferAllocateInfo.calloc(stack).sType$Default()
				.commandPool(pool).level(VK10.VK_COMMAND_BUFFER_LEVEL_PRIMARY).commandBufferCount(commands.length), buffers));
			for (int i = 0; i < commands.length; i++) {
				commands[i] = new VkCommandBuffer(buffers.get(i), device);
			}
		}
		for (Thread one : new Thread[] {watcher, thread}) {
			one.setDaemon(true);
			one.setPriority(Thread.MAX_PRIORITY);
			one.start();
		}
	}

	private Image createImage(MemoryStack parent) {
		try (MemoryStack stack = parent.push()) {
			VkImageCreateInfo info = VkImageCreateInfo.calloc(stack).sType$Default()
				.imageType(VK10.VK_IMAGE_TYPE_2D).format(surface.format).mipLevels(1).arrayLayers(1)
				.samples(VK10.VK_SAMPLE_COUNT_1_BIT).tiling(VK10.VK_IMAGE_TILING_OPTIMAL)
				.usage(VK10.VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK10.VK_IMAGE_USAGE_TRANSFER_DST_BIT);
			int graphics = surface.device.graphicsQueue().queueFamilyIndex();
			if (graphics != queue.queueFamilyIndex()) {
				info.sharingMode(VK10.VK_SHARING_MODE_CONCURRENT).queueFamilyIndexCount(2).pQueueFamilyIndices(stack.ints(graphics, queue.queueFamilyIndex()));
			}
			info.extent().set(surface.width, surface.height, 1);
			VmaAllocationCreateInfo allocation = VmaAllocationCreateInfo.calloc(stack).usage(Vma.VMA_MEMORY_USAGE_AUTO_PREFER_DEVICE);
			LongBuffer image = stack.mallocLong(1);
			PointerBuffer memory = stack.mallocPointer(1);
			check("vmaCreateImage", Vma.vmaCreateImage(surface.device.vma(), info, allocation, image, memory, null));
			return new Image(image.get(0), memory.get(0));
		}
	}

	private long createSemaphore(MemoryStack parent, boolean counts) {
		try (MemoryStack stack = parent.push()) {
			VkSemaphoreCreateInfo info = VkSemaphoreCreateInfo.calloc(stack).sType$Default();
			if (counts) {
				info.pNext(VkSemaphoreTypeCreateInfo.calloc(stack).sType$Default().semaphoreType(VK12.VK_SEMAPHORE_TYPE_TIMELINE));
			}
			LongBuffer made = stack.mallocLong(1);
			check("vkCreateSemaphore", VK10.vkCreateSemaphore(device, info, null, made));
			return made.get(0);
		}
	}

	private static void check(String what, int result) {
		if (result < 0) {
			throw new VulkanException(what, result);
		}
	}

	Surface surface() {
		return surface;
	}

	/** The window has changed, and needs a new swapchain. */
	@Override
	public boolean isOutdated() {
		return outdated;
	}

	@Override
	public @Nullable Throwable failure() {
		return failure;
	}

	@Override
	public long shown() {
		return shown.get();
	}

	@Override
	public double delay() {
		return delay;
	}

	/** So that the game does not read the mouse for a frame that would then wait in line. */
	@Override
	public void waitForTurn() {
		waitForRoom();
		gameSleeper.until(System.nanoTime() + hold);
	}

	/** Allowing fewer frames on their way would leave the card waiting for a slow processor. */
	private synchronized void waitForRoom() {
		long until = System.nanoTime() + LONGEST_WAIT;
		while (given - done >= SLOTS && isRunning()) {
			long left = until - System.nanoTime();
			if (left <= 0) {
				return;
			}
			try {
				wait(left / 1_000_000 + 1);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return;
			}
		}
	}

	private boolean isRunning() {
		return !stopping && !outdated && failure == null;
	}

	/** Leaves both pictures of a frame, as the last thing the game does in it. Does nothing if there is no room. */
	@Override
	public void record(VulkanCommandEncoder encoder, @Nullable GpuTextureView middle, GpuTextureView real) {
		next = null;
		waitForRoom();
		int index;
		long pendingCopy;
		synchronized (this) {
			if (given - done >= SLOTS || !isRunning()) {
				return;
			}
			index = (int) (given % SLOTS);
			pendingCopy = slotCopy[index];
		}
		if (pendingCopy > 0) {
			waitFor(copied, pendingCopy);
		}
		int width = Math.min(surface.width, real.getWidth(0));
		int height = Math.min(surface.height, real.getHeight(0));
		VkCommandBuffer buffer = encoder.allocateAndBeginTransientCommandBuffer();
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VulkanCommandEncoder.memoryBarrier(buffer, stack);
			if (middle != null) {
				blit(buffer, stack, middle, slots[index].middle, width, height);
			}
			blit(buffer, stack, real, slots[index].real, width, height);
		}
		check("vkEndCommandBuffer", VK10.vkEndCommandBuffer(buffer));
		encoder.execute(buffer);
		next = new Waiting(index, given + 1, middle != null, width, height);
		encoder.signalSemaphore(ready, next.value, VK10.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT);
	}

	/** The pictures of the game are upside down. */
	private static void blit(VkCommandBuffer commands, MemoryStack parent, GpuTextureView from, Image to, int width, int height) {
		try (MemoryStack stack = parent.push()) {
			layout(commands, stack, to.image, VK10.VK_IMAGE_LAYOUT_UNDEFINED, VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
				VK10.VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, 0, VK10.VK_ACCESS_TRANSFER_WRITE_BIT);
			VkImageBlit.Buffer region = VkImageBlit.calloc(1, stack);
			region.srcSubresource().aspectMask(COLOR).layerCount(1);
			region.dstSubresource().aspectMask(COLOR).layerCount(1);
			region.srcOffsets(1).set(width, height, 1);
			region.dstOffsets(0).set(0, height, 0);
			region.dstOffsets(1).set(width, 0, 1);
			VK10.vkCmdBlitImage(commands, ((VulkanGpuTexture) from.texture()).vkImage(), VK10.VK_IMAGE_LAYOUT_GENERAL,
				to.image, VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region, VK10.VK_FILTER_NEAREST);
			layout(commands, stack, to.image, VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK10.VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
				VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, VK10.VK_ACCESS_TRANSFER_WRITE_BIT, VK10.VK_ACCESS_TRANSFER_READ_BIT);
		}
	}

	private static void layout(VkCommandBuffer commands, MemoryStack stack, long image, int from, int to, int srcStage, int dstStage, int written, int used) {
		VkImageMemoryBarrier.Buffer barrier = VkImageMemoryBarrier.calloc(1, stack).sType$Default().oldLayout(from).newLayout(to)
			.srcAccessMask(written).dstAccessMask(used)
			.srcQueueFamilyIndex(VK10.VK_QUEUE_FAMILY_IGNORED).dstQueueFamilyIndex(VK10.VK_QUEUE_FAMILY_IGNORED).image(image);
		barrier.subresourceRange().aspectMask(COLOR).levelCount(1).layerCount(1);
		VK10.vkCmdPipelineBarrier(commands, srcStage, dstStage, 0, null, null, barrier);
	}

	/** Once what {@link #record} left is on its way to the card. */
	@Override
	public synchronized void hand() {
		if (next != null) {
			drawing.add(next);
			next = null;
			given++;
			notifyAll();
		}
	}

	private interface Step {
		void run() throws InterruptedException;
	}

	/** Again and again until it is stopped or fails. */
	private void run(Step step) {
		try {
			while (!stopping) {
				step.run();
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (VulkanException e) {
			if (e.result == KHRSwapchain.VK_ERROR_OUT_OF_DATE_KHR || e.result == KHRSurface.VK_ERROR_SURFACE_LOST_KHR) {
				outdated = true;
			} else {
				failure = e;
			}
		} catch (Throwable e) {
			failure = e;
		} finally {
			synchronized (this) {
				notifyAll();
			}
		}
	}

	private synchronized <T> @Nullable T take(ArrayDeque<T> from) throws InterruptedException {
		while (from.isEmpty() && !stopping) {
			wait();
		}
		return stopping ? null : from.poll();
	}

	private void watch() throws InterruptedException {
		Waiting frame = take(drawing);
		if (frame != null && waitFor(ready, frame.value)) {
			long time = System.nanoTime();
			synchronized (this) {
				waiting.add(new Ready(frame, time));
				notifyAll();
			}
		}
	}

	private void showNext() throws InterruptedException {
		Ready next = take(waiting);
		if (next != null) {
			long lastCopy = show(next.frame, next.time);
			synchronized (this) {
				slotCopy[next.frame.slot] = lastCopy;
				done++;
				notifyAll();
			}
		}
	}

	/** @return false if there is no longer any need for it */
	private boolean waitFor(long semaphore, long value) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkSemaphoreWaitInfo info = VkSemaphoreWaitInfo.calloc(stack).sType$Default().semaphoreCount(1)
				.pSemaphores(stack.longs(semaphore)).pValues(stack.longs(value));
			while (true) {
				int result = VK12.vkWaitSemaphores(device, info, SECOND / 10);
				check("vkWaitSemaphores", result);
				if (result == VK10.VK_SUCCESS) {
					return true;
				}
				if (stopping) {
					return false;
				}
			}
		}
	}

	private long show(Waiting frame, long ready) {
		long now = System.nanoTime();
		long time = pacing.middle(ready, now);
		hold = pacing.hold(hold, ready, now);
		// Under VSync FIFO, the swapchain itself paces consecutive presents to each VBlank.
		// Sleeping half an interval before vkQueuePresentKHR pushes presents past VBlank and drops 144 Hz to ~92 Hz.
		boolean fifoPaced = surface.vsync && surface.refreshNanos > 0 && pacing.stepNanos() <= surface.refreshNanos * 1.15;
		Slot slot = slots[frame.slot];
		if (frame.hasMiddle) {
			int image = copy(slot.middle, frame);
			if (!fifoPaced) {
				sleeper.until(time);
			}
			long shownAt = present(image, true, ready);
			time = fifoPaced ? shownAt + Math.round(surface.refreshNanos * 0.78) : pacing.real(Math.max(time, shownAt));
		}
		int image = copy(slot.real, frame);
		sleeper.until(time);
		long shownAt = present(image, false, ready);
		pacing.shown(fifoPaced ? shownAt : Math.max(time, shownAt));
		long lastCopy = copies;
		acquire();
		double late = (shownAt - ready) / 1e6;
		delay += (late - delay) * 0.05;
		return lastCopy;
	}

	/**
	 * Asks for the next image of the screen. The one shown before has to leave first, which may take some milliseconds, so
	 * it is better done while there is nothing to show.
	 */
	private void acquire() {
		if (held != UNFINISHED) {
			return;
		}
		turn = (turn + 1) % commands.length;
		// Its semaphore may only be asked for again once the copy that waited for it is done.
		if (commandCopy[turn] > 0 && !waitFor(copied, commandCopy[turn])) {
			return;
		}
		try (MemoryStack stack = MemoryStack.stackPush()) {
			IntBuffer index = stack.mallocInt(1);
			while (!stopping) {
				int result = KHRSwapchain.vkAcquireNextImageKHR(device, surface.swapchain, SECOND / 10, acquired[turn], VK10.VK_NULL_HANDLE, index);
				check("vkAcquireNextImageKHR", result);
				if (result != VK10.VK_TIMEOUT && result != VK10.VK_NOT_READY) {
					held = index.get(0);
					return;
				}
			}
		}
	}

	/** Schedules the copy into an image of the screen without stalling the CPU on completion before present. */
	private int copy(Image from, Waiting frame) {
		acquire();
		int image = held;
		if (image == UNFINISHED) {
			return UNFINISHED;
		}
		VkCommandBuffer buffer = commands[turn];
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long to = surface.images[image];
			check("vkBeginCommandBuffer", VK10.vkBeginCommandBuffer(buffer, VkCommandBufferBeginInfo.calloc(stack).sType$Default()
				.flags(VK10.VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT)));
			// From the stage that waits for the image, or the card could change it while the screen still reads it.
			layout(buffer, stack, to, VK10.VK_IMAGE_LAYOUT_UNDEFINED, VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
				VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, 0, VK10.VK_ACCESS_TRANSFER_WRITE_BIT);
			VkImageCopy.Buffer region = VkImageCopy.calloc(1, stack);
			region.srcSubresource().aspectMask(COLOR).layerCount(1);
			region.dstSubresource().aspectMask(COLOR).layerCount(1);
			region.extent().set(frame.width, frame.height, 1);
			VK10.vkCmdCopyImage(buffer, from.image, VK10.VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, to, VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, region);
			layout(buffer, stack, to, VK10.VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, KHRSwapchain.VK_IMAGE_LAYOUT_PRESENT_SRC_KHR,
				VK10.VK_PIPELINE_STAGE_TRANSFER_BIT, VK10.VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, VK10.VK_ACCESS_TRANSFER_WRITE_BIT, 0);
			check("vkEndCommandBuffer", VK10.vkEndCommandBuffer(buffer));
			long value = ++copies;
			submit(stack, buffer, value, presentable[image]);
			commandCopy[turn] = value;
			held = UNFINISHED;
			return image;
		}
	}

	/** Once the image that was asked for last is there. */
	private void submit(MemoryStack stack, VkCommandBuffer buffer, long value, long signal) {
		VkSubmitInfo submit = VkSubmitInfo.calloc(stack).sType$Default()
			.waitSemaphoreCount(1).pWaitSemaphores(stack.longs(acquired[turn])).pWaitDstStageMask(stack.ints(VK10.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT))
			.pCommandBuffers(stack.pointers(buffer)).pSignalSemaphores(stack.longs(signal, copied));
		// Those that do not count ignore their value.
		submit.pNext(VkTimelineSemaphoreSubmitInfo.calloc(stack).sType$Default()
			.waitSemaphoreValueCount(1).pWaitSemaphoreValues(stack.longs(0)).signalSemaphoreValueCount(2).pSignalSemaphoreValues(stack.longs(0, value)));
		synchronized (QUEUE) {
			check("vkQueueSubmit", VK10.vkQueueSubmit(queue.vkQueue(), submit, VK10.VK_NULL_HANDLE));
		}
	}

	private long present(int image, boolean generated, long readyAt) {
		if (image == UNFINISHED) {
			return System.nanoTime();
		}
		try (MemoryStack stack = MemoryStack.stackPush()) {
			VkPresentInfoKHR info = VkPresentInfoKHR.calloc(stack).sType$Default().swapchainCount(1)
				.pWaitSemaphores(stack.longs(presentable[image])).pSwapchains(stack.longs(surface.swapchain)).pImageIndices(stack.ints(image));
			long time = System.nanoTime();
			int result;
			synchronized (QUEUE) {
				result = KHRSwapchain.vkQueuePresentKHR(queue.vkQueue(), info);
			}
			check("vkQueuePresentKHR", result);
			if (result == KHRSwapchain.VK_SUBOPTIMAL_KHR) {
				outdated = true;
			}
			shown.incrementAndGet();
			FrameGeneration.Listener told = listener;
			if (told != null) {
				told.shown(generated, readyAt, time);
			}
			return time;
		}
	}

	/**
	 * What was still waiting is never shown.
	 *
	 * @return whether the swapchain can still be used, and not only be destroyed
	 */
	@Override
	public boolean stop() {
		synchronized (this) {
			stopping = true;
			notifyAll();
		}
		try {
			watcher.join(LONGEST_STOP);
			thread.join(LONGEST_STOP);
			if (watcher.isAlive() || thread.isAlive()) {
				// The screen may be off. The game would wait for it as well, and is about to take the swapchain away.
				LOG.warn("The screen does not answer");
				watcher.join(LONGEST_SILENCE);
				thread.join(LONGEST_SILENCE);
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		if (watcher.isAlive() || thread.isAlive()) {
			// Better to lose some memory than to take away what it is using.
			LOG.error("The pictures between frames did not stop");
			return false;
		}
		boolean holding = held != UNFINISHED;
		if (holding) {
			// Nobody may take the semaphore away before it is used.
			try (MemoryStack stack = MemoryStack.stackPush()) {
				VkSubmitInfo wait = VkSubmitInfo.calloc(stack).sType$Default().waitSemaphoreCount(1)
					.pWaitSemaphores(stack.longs(acquired[turn])).pWaitDstStageMask(stack.ints(VK10.VK_PIPELINE_STAGE_ALL_COMMANDS_BIT));
				VK10.vkQueueSubmit(queue.vkQueue(), wait, VK10.VK_NULL_HANDLE);
			}
		}
		queue.waitIdle();
		VK10.vkDestroyCommandPool(device, pool, null);
		// The game may have given the card something for them that it has not done yet.
		surface.device.createCommandEncoder().queueForDestroy(() -> {
			for (Slot slot : slots) {
				Vma.vmaDestroyImage(surface.device.vma(), slot.middle.image, slot.middle.memory);
				Vma.vmaDestroyImage(surface.device.vma(), slot.real.image, slot.real.memory);
			}
			VK10.vkDestroySemaphore(device, ready, null);
			VK10.vkDestroySemaphore(device, copied, null);
			for (long semaphore : acquired) {
				VK10.vkDestroySemaphore(device, semaphore, null);
			}
			for (long semaphore : presentable) {
				VK10.vkDestroySemaphore(device, semaphore, null);
			}
		});
		return !holding;
	}
}
