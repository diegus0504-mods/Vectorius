/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.frames;

import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * The debug layer of DirectX 12, only while developing: {@code -Dvectorius.directxCheck=folder}, with the x64 files of the NuGet
 * package Microsoft.Direct3D.D3D12 1.621. Nothing has to be installed. With {@code vectorius.directxCheck.gpu} the shaders are checked too.
 */
final class DirectXCheck {
	static final @Nullable String FOLDER = System.getProperty("vectorius.directxCheck");
	private static final Logger LOG = LoggerFactory.getLogger("Vectorius");
	private static final int VERSION = 621;
	private static final String CONFIGURATION_CLASS = "7cda6aca-a03e-49c8-9458-0334d20e07ce";
	private static final String CONFIGURATION = "8aaf9303-ad25-48b9-9a57-d9c37e009d9f";
	private static final String DEVICE_FACTORY = "61f307d3-d34e-4e7c-8374-3ba4de23cccb";
	private static final String DEBUG_CLASS = "f2352aeb-dd84-49fe-b97b-a9dcfdcc1b4f";
	private static final String DEBUG = "affaa4ca-63fe-4d8e-b8ad-159000af4304";
	private static final String DEBUG_DEVICE = "3febd6dd-4973-4787-8194-e45f9e28923e";
	private static final String MESSAGES = "0742a90b-c387-483f-b946-30a7e4e61458";
	private static final String[] SEVERITIES = {"corruption", "error", "warning", "info", "message"};
	private static final int WARNING = 2;
	private static final int REPEATS = 3;

	private final long device;
	private final long messages;
	private final Map<Integer, Integer> seen = new HashMap<>();

	private DirectXCheck(long device, long messages) {
		this.device = device;
		this.messages = messages;
		LOG.info("DirectX check: on");
	}

	static @Nullable DirectXCheck of(long device) {
		return FOLDER == null ? null : new DirectXCheck(device, query(device, MESSAGES));
	}

	/** Like D3D12CreateDevice, with what is checked turned on. */
	static int createDevice(long getInterface, long adapter, int level, long id, long made) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			DirectX.check("D3D12GetInterface", DirectX.invoke(getInterface, DirectX.id(stack, CONFIGURATION_CLASS), DirectX.id(stack, CONFIGURATION), made));
			long configuration = MemoryUtil.memGetAddress(made);
			Path program = Path.of(ProcessHandle.current().info().command().orElseThrow()).getParent();
			long folder = MemoryUtil.memAddress(stack.UTF8(program.relativize(Path.of(FOLDER).toAbsolutePath()) + "\\"));
			DirectX.check("CreateDeviceFactory", DirectX.call(configuration, 4, VERSION, folder, DirectX.id(stack, DEVICE_FACTORY), made));
			long factory = MemoryUtil.memGetAddress(made);
			DirectX.check("GetConfigurationInterface", DirectX.call(factory, 7, DirectX.id(stack, DEBUG_CLASS), DirectX.id(stack, DEBUG), made));
			long debug = MemoryUtil.memGetAddress(made);
			DirectX.call(debug, 3);
			DirectX.call(debug, 4, Boolean.getBoolean("vectorius.directxCheck.gpu") ? 1 : 0);
			int result = DirectX.call(factory, 9, adapter, level, id, made);
			DirectX.release(debug);
			DirectX.release(factory);
			DirectX.release(configuration);
			return result;
		}
	}

	private static long query(long object, String what) {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long made = stack.ncalloc(8, 1, 8);
			DirectX.check("QueryInterface", DirectX.call(object, 0, DirectX.id(stack, what), made));
			return MemoryUtil.memGetAddress(made);
		}
	}

	void read() {
		read(WARNING);
	}

	private void read(int least) {
		int count = DirectX.call(messages, 8);
		for (int i = 0; i < count; i++) {
			try (MemoryStack stack = MemoryStack.stackPush()) {
				long size = stack.ncalloc(8, 1, 8);
				DirectX.call(messages, 5, i, 0, size);
				long message = MemoryUtil.nmemAllocChecked(MemoryUtil.memGetLong(size));
				DirectX.call(messages, 5, i, message, size);
				int severity = MemoryUtil.memGetInt(message + 4);
				int kind = MemoryUtil.memGetInt(message + 8);
				if (severity <= least && (least > WARNING || seen.merge(kind, 1, Integer::sum) <= REPEATS)) {
					LOG.warn("DirectX check: {} {}: {}", SEVERITIES[severity], kind, MemoryUtil.memUTF8(MemoryUtil.memGetAddress(message + 16)));
				}
				MemoryUtil.nmemFree(message);
			}
		}
		DirectX.call(messages, 4);
	}

	/** Also says what was left behind: only the device itself, its queue and this should be. */
	void close() {
		read();
		LOG.info("DirectX check: seen {}", seen);
		long debug = query(device, DEBUG_DEVICE);
		DirectX.call(debug, 5, 2 | 4);
		read(SEVERITIES.length);
		DirectX.release(debug);
		DirectX.release(messages);
	}
}
