/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.latency;

import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;
import org.lwjgl.sdl.SDLVideo;
import org.lwjgl.sdl.SDL_DisplayMode;
import org.lwjgl.system.APIUtil;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.SharedLibrary;

import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;

/**
 * Tracks the refresh period and VBlank phase of the display in the time of {@link System#nanoTime}.
 * Uses Windows DWM composition timing when active and consistent with the window's monitor, and falls back
 * to the SDL refresh rate phased by VSync unblock timestamps otherwise.
 */
final class RefreshClock implements SyncPacer.Sync {
	private static final long POLL_DWM = 250_000_000L;
	private static final long POLL_SDL = 1_000_000_000L;
	private static final long MIN_PERIOD = 1_000_000L;
	private static final long MAX_PERIOD = 50_000_000L;
	/** Packed size of Win32 DWM_TIMING_INFO (pshpack1). */
	private static final int DWM_TIMING_SIZE = 292;
	private static final int OFFSET_QPC_PERIOD = 12;
	private static final int OFFSET_QPC_VBLANK = 28;
	private static final long STALE_VBLANK = 500_000_000L;

	private static boolean dwmChecked;
	private static @Nullable SharedLibrary dwmapi;
	private static @Nullable SharedLibrary kernel32;
	private static @Nullable MethodHandle dwmTiming;
	private static @Nullable MethodHandle qpc;
	private static @Nullable MethodHandle qpf;
	private static long qpcFreq;

	private long period;
	private long vblank;
	private long sdlPeriod;
	private long lastDwm;
	private long lastSdl;
	private boolean usingDwm;

	private static void initDwm() {
		if (dwmChecked) {
			return;
		}
		dwmChecked = true;
		String root = System.getenv("SystemRoot");
		if (root == null || !System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win")) {
			return;
		}
		try {
			Path system = Path.of(root, "System32");
			kernel32 = APIUtil.apiCreateLibrary(system.resolve("kernel32.dll").toString());
			dwmapi = APIUtil.apiCreateLibrary(system.resolve("dwmapi.dll").toString());
			long qpcAddr = kernel32.getFunctionAddress("QueryPerformanceCounter");
			long qpfAddr = kernel32.getFunctionAddress("QueryPerformanceFrequency");
			long dwmAddr = dwmapi.getFunctionAddress("DwmGetCompositionTimingInfo");
			if (qpcAddr == 0 || qpfAddr == 0 || dwmAddr == 0) {
				return;
			}
			Linker linker = Linker.nativeLinker();
			qpc = linker.downcallHandle(MemorySegment.ofAddress(qpcAddr), FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG));
			qpf = linker.downcallHandle(MemorySegment.ofAddress(qpfAddr), FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG));
			dwmTiming = linker.downcallHandle(MemorySegment.ofAddress(dwmAddr), FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG));
			try (MemoryStack stack = MemoryStack.stackPush()) {
				long ptr = stack.ncalloc(8, 1, 8);
				if ((int) qpf.invokeExact(ptr) != 0) {
					qpcFreq = MemoryUtil.memGetLong(ptr);
				}
			}
		} catch (Throwable ignored) {
			qpcFreq = 0;
		}
	}

	@Override
	public boolean active() {
		Minecraft mc = Minecraft.getInstance();
		return mc != null && mc.options.enableVsync().get();
	}

	@Override
	public long period() {
		update(System.nanoTime());
		return period;
	}

	@Override
	public long vblank() {
		return vblank;
	}

	/** Called when a VSync-blocking present/acquire call unblocks, to lock phase when DWM is unavailable. */
	void observeUnblock(long time) {
		if (usingDwm || sdlPeriod <= 0) {
			return;
		}
		period = sdlPeriod;
		if (vblank == 0) {
			vblank = time;
			return;
		}
		long k = Math.round((double) (time - vblank) / period);
		long predicted = vblank + k * period;
		long error = time - predicted;
		vblank = predicted + error / 4;
	}

	private void update(long now) {
		if (lastSdl == 0 || now - lastSdl > POLL_SDL) {
			lastSdl = now;
			sdlPeriod = readSdlPeriod();
		}
		initDwm();
		if (qpcFreq > 0 && dwmTiming != null && (lastDwm == 0 || now - lastDwm > POLL_DWM)) {
			lastDwm = now;
			usingDwm = readDwm();
		}
		if (!usingDwm && sdlPeriod > 0) {
			period = sdlPeriod;
		}
	}

	private boolean readDwm() {
		try (MemoryStack stack = MemoryStack.stackPush()) {
			long buf = stack.ncalloc(8, 1, DWM_TIMING_SIZE);
			MemoryUtil.memPutInt(buf, DWM_TIMING_SIZE);
			if ((int) dwmTiming.invokeExact(0L, buf) != 0) {
				return false;
			}
			long qpcPeriod = MemoryUtil.memGetLong(buf + OFFSET_QPC_PERIOD);
			long qpcVBlank = MemoryUtil.memGetLong(buf + OFFSET_QPC_VBLANK);
			if (qpcPeriod <= 0 || qpcVBlank <= 0) {
				return false;
			}
			long qpcPtr = stack.ncalloc(8, 1, 8);
			long bestTook = Long.MAX_VALUE;
			long qpcNow = 0;
			long nanoNow = 0;
			for (int i = 0; i < 3; i++) {
				long before = System.nanoTime();
				if ((int) qpc.invokeExact(qpcPtr) == 0) {
					return false;
				}
				long after = System.nanoTime();
				long took = after - before;
				if (took < bestTook) {
					bestTook = took;
					qpcNow = MemoryUtil.memGetLong(qpcPtr);
					nanoNow = before + took / 2;
				}
			}
			double toNanos = 1e9 / qpcFreq;
			long p = Math.round(qpcPeriod * toNanos);
			if (p < MIN_PERIOD || p > MAX_PERIOD) {
				return false;
			}
			if (sdlPeriod > 0 && Math.abs(p - sdlPeriod) > sdlPeriod / 20) {
				return false;
			}
			long delta = Math.round((qpcVBlank - qpcNow) * toNanos);
			if (Math.abs(delta) > STALE_VBLANK) {
				return false;
			}
			period = p;
			long measured = nanoNow + delta;
			if (vblank == 0 || Math.abs(measured - vblank) > STALE_VBLANK) {
				vblank = measured;
			} else {
				long k = Math.round((double) (measured - vblank) / p);
				long predicted = vblank + k * p;
				vblank = predicted + (measured - predicted) / 4;
			}
			return true;
		} catch (Throwable ignored) {
			return false;
		}
	}

	private static long readSdlPeriod() {
		Minecraft mc = Minecraft.getInstance();
		if (mc == null || mc.getWindow() == null) {
			return 0;
		}
		SDL_DisplayMode mode = SDLVideo.SDL_GetCurrentDisplayMode(SDLVideo.SDL_GetDisplayForWindow(mc.getWindow().handle()));
		if (mode == null || mode.refresh_rate() <= 0) {
			return 0;
		}
		long p = Math.round(1e9 / mode.refresh_rate());
		return p >= MIN_PERIOD && p <= MAX_PERIOD ? p : 0;
	}
}
