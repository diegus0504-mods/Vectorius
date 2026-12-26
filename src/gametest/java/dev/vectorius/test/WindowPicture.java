/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLProperties;
import org.lwjgl.sdl.SDLVideo;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.util.Arrays;

/** What Windows shows in the window of the game, and nothing else of the screen: for who draws there without telling. */
final class WindowPicture {
	private static final int ONLY_INSIDE = 1;
	private static final int DRAWN_BY_THE_CARD = 2;

	private WindowPicture() {
	}

	private static long call(String library, String name, long... arguments) {
		MemoryLayout[] layouts = new MemoryLayout[arguments.length];
		Arrays.fill(layouts, ValueLayout.JAVA_LONG);
		MemorySegment function = SymbolLookup.libraryLookup(library, Arena.global()).findOrThrow(name);
		try {
			return (long) Linker.nativeLinker().downcallHandle(function, FunctionDescriptor.of(ValueLayout.JAVA_LONG, layouts)).asSpreader(long[].class, arguments.length).invoke(arguments);
		} catch (Throwable e) {
			throw new IllegalStateException(e);
		}
	}

	static NativeImage take() {
		var window = Minecraft.getInstance().getWindow();
		int width = window.getWidth();
		int height = window.getHeight();
		long handle = SDLProperties.SDL_GetPointerProperty(SDLVideo.SDL_GetWindowProperties(window.handle()), SDLVideo.SDL_PROP_WINDOW_WIN32_HWND_POINTER, 0);
		try (Arena arena = Arena.ofConfined()) {
			MemorySegment header = arena.allocate(48, 8);
			header.set(ValueLayout.JAVA_INT, 0, 40);
			header.set(ValueLayout.JAVA_INT, 4, width);
			header.set(ValueLayout.JAVA_INT, 8, -height);
			header.set(ValueLayout.JAVA_SHORT, 12, (short) 1);
			header.set(ValueLayout.JAVA_SHORT, 14, (short) 32);
			MemorySegment bits = arena.allocate(8, 8);
			long context = call("gdi32", "CreateCompatibleDC", 0);
			long bitmap = call("gdi32", "CreateDIBSection", context, header.address(), 0, bits.address(), 0, 0);
			long before = call("gdi32", "SelectObject", context, bitmap);
			if ((int) call("user32", "PrintWindow", handle, context, ONLY_INSIDE | DRAWN_BY_THE_CARD) == 0) {
				throw new IllegalStateException("Windows does not give the picture");
			}
			call("gdi32", "GdiFlush");
			MemorySegment pixels = MemorySegment.ofAddress(bits.get(ValueLayout.JAVA_LONG, 0)).reinterpret((long) width * height * 4);
			NativeImage image = new NativeImage(width, height, false);
			for (int y = 0; y < height; y++) {
				for (int x = 0; x < width; x++) {
					image.setPixel(x, y, 0xFF000000 | pixels.getAtIndex(ValueLayout.JAVA_INT, (long) y * width + x));
				}
			}
			call("gdi32", "SelectObject", context, before);
			call("gdi32", "DeleteObject", bitmap);
			call("gdi32", "DeleteDC", context);
			return image;
		}
	}
}
