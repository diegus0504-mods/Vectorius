/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.frames;

import org.jspecify.annotations.Nullable;
import org.lwjgl.system.APIUtil;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.SharedLibrary;

import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.UUID;

/** The little of DirectX 12 that {@link XessDisplay} needs. Its objects are addresses, and their functions are known by their place in a table. */
final class DirectX implements AutoCloseable {
	static final String SWAPCHAIN = "94d99bdb-f1f8-4ab0-b236-7da0170edab1";
	private static final String FACTORY = "1bc6ea02-ef36-464f-bf0c-21ca39e5168a";
	private static final String ADAPTER = "2411e7e1-12ac-4ccf-bd14-9798e8534dc0";
	private static final String DEVICE = "189819f1-1db6-4b57-be54-1821339b85f7";
	private static final String QUEUE = "0ec870a6-5d7e-4c22-8cfc-5baae07616ed";
	private static final String ALLOCATOR = "6102dee4-af59-4b09-b999-b44d73f09b24";
	private static final String COMMANDS = "5b160d0f-ac1b-4185-8ba8-b3ae42a5a455";
	private static final String FENCE = "0a753dcf-c4d8-4b91-adf6-be5a60d95a76";
	static final String RESOURCE = "696442be-a72e-4059-bc79-5b5c98040fad";

	private static final int RELEASE = 2;
	private static final int FEATURE_LEVEL_12 = 0xC000;
	private static final int SHARED = 1;
	private static final int GENERIC_ALL = 0x10000000;
	private static final int WHOLE = -1;
	private static final int STATE_PRESENT = 0;
	private static final int STATE_COPY_DEST = 0x400;

	private static final MethodHandle[] CALLS = new MethodHandle[12];
	private static SharedLibrary dxgi;
	private static SharedLibrary d3d12;
	private static SharedLibrary kernel;

	final long factory;
	final long device;
	final long queue;
	final @Nullable DirectXCheck checker;

	/** @param luid of the card the game draws with */
	DirectX(long luid) {
		if (d3d12 == null) {
			Path system = Path.of(System.getenv("SystemRoot"), "System32");
			kernel = APIUtil.apiCreateLibrary(system.resolve("kernel32.dll").toString());
			dxgi = APIUtil.apiCreateLibrary(system.resolve("dxgi.dll").toString());
			d3d12 = APIUtil.apiCreateLibrary(system.resolve("d3d12.dll").toString());
		}
		long newFactory = 0;
		long newDevice = 0;
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long made = stack.ncalloc(8, 1, 8);
			check("CreateDXGIFactory2", invoke(dxgi.getFunctionAddress("CreateDXGIFactory2"), 0, id(stack, FACTORY), made));
			newFactory = MemoryUtil.memGetAddress(made);
			check("EnumAdapterByLuid", call(newFactory, 26, luid, id(stack, ADAPTER), made));
			long adapter = MemoryUtil.memGetAddress(made);
			try {
				check("D3D12CreateDevice", DirectXCheck.FOLDER != null ? DirectXCheck.createDevice(d3d12.getFunctionAddress("D3D12GetInterface"), adapter, FEATURE_LEVEL_12, id(stack, DEVICE), made)
					: invoke(d3d12.getFunctionAddress("D3D12CreateDevice"), adapter, FEATURE_LEVEL_12, id(stack, DEVICE), made));
			} finally {
				release(adapter);
			}
			newDevice = MemoryUtil.memGetAddress(made);
			check("CreateCommandQueue", call(newDevice, 8, stack.ncalloc(8, 1, 16), id(stack, QUEUE), made));
			queue = MemoryUtil.memGetAddress(made);
			device = newDevice;
			factory = newFactory;
			checker = DirectXCheck.of(device);
		} catch (RuntimeException e) {
			release(newDevice);
			release(newFactory);
			throw e;
		}
	}

	/** Any function that takes numbers and addresses and says how it went. */
	static int invoke(long function, long... arguments) {
		int count = arguments.length;
		MethodHandle handle = CALLS[count];
		if (handle == null) {
			MemoryLayout[] layouts = new MemoryLayout[count];
			Arrays.fill(layouts, ValueLayout.JAVA_LONG);
			handle = Linker.nativeLinker().downcallHandle(FunctionDescriptor.of(ValueLayout.JAVA_INT, layouts)).asSpreader(long[].class, count)
				.asType(MethodType.methodType(int.class, MemorySegment.class, long[].class));
			CALLS[count] = handle;
		}
		try {
			return (int) handle.invokeExact(MemorySegment.ofAddress(function), arguments);
		} catch (Throwable e) {
			throw new IllegalStateException(e);
		}
	}

	static int call(long object, int method, long... arguments) {
		long[] all = new long[arguments.length + 1];
		all[0] = object;
		System.arraycopy(arguments, 0, all, 1, arguments.length);
		return invoke(MemoryUtil.memGetAddress(MemoryUtil.memGetAddress(object) + 8L * method), all);
	}

	static void release(long object) {
		if (object != 0) {
			call(object, RELEASE);
		}
	}

	static void check(String what, int result) {
		if (result < 0) {
			throw new IllegalStateException(what + " failed, error " + Integer.toHexString(result));
		}
	}

	static long id(MemoryStack stack, String name) {
		UUID id = UUID.fromString(name);
		long address = stack.nmalloc(8, 16);
		MemoryUtil.memPutInt(address, (int) (id.getMostSignificantBits() >>> 32));
		MemoryUtil.memPutShort(address + 4, (short) (id.getMostSignificantBits() >>> 16));
		MemoryUtil.memPutShort(address + 6, (short) id.getMostSignificantBits());
		MemoryUtil.memPutLong(address + 8, Long.reverseBytes(id.getLeastSignificantBits()));
		return address;
	}

	/** Can be used by Vulkan, too. */
	long createSharedTexture(int format, int width, int height) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long heap = stack.ncalloc(8, 1, 20);
			MemoryUtil.memPutInt(heap, 1);
			long description = stack.ncalloc(8, 1, 56);
			MemoryUtil.memPutInt(description, 3);
			MemoryUtil.memPutLong(description + 16, width);
			MemoryUtil.memPutInt(description + 24, height);
			MemoryUtil.memPutShort(description + 28, (short) 1);
			MemoryUtil.memPutShort(description + 30, (short) 1);
			MemoryUtil.memPutInt(description + 32, format);
			MemoryUtil.memPutInt(description + 36, 1);
			long made = stack.ncalloc(8, 1, 8);
			check("CreateCommittedResource", call(device, 27, heap, SHARED, description, 0, 0, id(stack, RESOURCE), made));
			return MemoryUtil.memGetAddress(made);
		}
	}

	/** Counts, like the timeline semaphores of Vulkan. */
	long createSharedFence() {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long made = stack.ncalloc(8, 1, 8);
			check("CreateFence", call(device, 36, 0, SHARED, id(stack, FENCE), made));
			return MemoryUtil.memGetAddress(made);
		}
	}

	static void closeHandle(long handle) {
		invoke(kernel.getFunctionAddress("CloseHandle"), handle);
	}

	/** For Vulkan. It has to be closed. */
	long share(long object) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long handle = stack.ncalloc(8, 1, 8);
			check("CreateSharedHandle", call(device, 31, object, 0, GENERIC_ALL, 0, handle));
			return MemoryUtil.memGetAddress(handle);
		}
	}

	long createAllocator() {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long made = stack.ncalloc(8, 1, 8);
			check("CreateCommandAllocator", call(device, 9, 0, id(stack, ALLOCATOR), made));
			return MemoryUtil.memGetAddress(made);
		}
	}

	/** Already begun. */
	long createCommands(long allocator) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long made = stack.ncalloc(8, 1, 8);
			check("CreateCommandList", call(device, 12, 0, 0, allocator, 0, id(stack, COMMANDS), made));
			return MemoryUtil.memGetAddress(made);
		}
	}

	/** All of a texture that is about to be shown, or was. */
	static void copyToScreen(long commands, long from, long to) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long barrier = stack.ncalloc(8, 1, 32);
			MemoryUtil.memPutAddress(barrier + 8, to);
			MemoryUtil.memPutInt(barrier + 16, WHOLE);
			MemoryUtil.memPutInt(barrier + 20, STATE_PRESENT);
			MemoryUtil.memPutInt(barrier + 24, STATE_COPY_DEST);
			call(commands, 26, 1, barrier);
			call(commands, 17, to, from);
			MemoryUtil.memPutInt(barrier + 20, STATE_COPY_DEST);
			MemoryUtil.memPutInt(barrier + 24, STATE_PRESENT);
			call(commands, 26, 1, barrier);
		}
	}

	void execute(long commands) {
		check("Close", call(commands, 9));
		try (MemoryStack stack = MemoryStack.stackPush()) {
			call(queue, 10, 1, stack.npointer(commands));
		}
	}

	/** Once everything the queue was given is done. */
	void signal(long fence, long value) {
		check("Signal", call(queue, 14, fence, value));
	}

	/** The queue does, not the caller. */
	void waitFor(long fence, long value) {
		check("Wait", call(queue, 15, fence, value));
	}

	/** Comes back when the fence has got there. */
	static void await(long fence, long value) {
		check("SetEventOnCompletion", call(fence, 9, value, 0));
	}

	@Override
	public void close() {
		if (checker != null) {
			checker.close();
		}
		release(queue);
		release(device);
		release(factory);
	}
}
