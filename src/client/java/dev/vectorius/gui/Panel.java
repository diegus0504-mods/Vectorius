/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.gui;

import dev.vectorius.Vectorius;
import dev.vectorius.compat.iris.FixedCost;
import dev.vectorius.latency.LatencyMode;
import dev.vectorius.upscale.UpscaleSettings;
import dev.vectorius.upscale.UpscaleSettings.Method;
import dev.vectorius.upscale.Upscaler;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** What the upscaler is doing, in a corner of the screen, and half of the screen without it to compare. */
public final class Panel {
	private static final String KEY = "vectorius.panel.";
	private static final int BACKGROUND = 0x90000000;
	private static final int WHITE = 0xFFFFFFFF;
	private static final long REFRESH = 500_000_000L;

	private enum Shown {
		NOTHING, NUMBERS, COMPARISON
	}

	private Shown shown = Shown.NOTHING;
	private final FrameTimes times = new FrameTimes();
	private List<Component> lines = List.of();
	private long refreshed;
	/** Those between frames included. */
	private double shownPerSecond;
	private long lastPictures;

	public void next() {
		shown = Shown.values()[(shown.ordinal() + 1) % Shown.values().length];
		Vectorius.upscaler().timer().setOn(shown != Shown.NOTHING);
		Vectorius.latency().setMeasuring(shown != Shown.NOTHING);
		FixedCost.setOn(shown != Shown.NOTHING);
		Vectorius.frames().setMeasuring(shown != Shown.NOTHING);
		Vectorius.upscaler().setComparing(shown == Shown.COMPARISON);
		if (shown == Shown.NUMBERS) {
			times.clear();
			lines = List.of();
			refreshed = System.nanoTime();
		}
	}

	public List<Component> lines() {
		return lines;
	}

	/** Once for every frame. */
	public void draw(GuiGraphicsExtractor graphics) {
		if (shown == Shown.NOTHING) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		long now = System.nanoTime();
		times.add(now);
		if (now - refreshed > REFRESH) {
			long pictures = Vectorius.frames().shown();
			shownPerSecond = Math.max(0, pictures - lastPictures) * 1e9 / (now - refreshed);
			lastPictures = pictures;
			refreshed = now;
			lines = describe(minecraft);
			addFixedCost(lines);
		}
		if (lines.isEmpty() || minecraft.gui.hud.getDebugOverlay().showDebugScreen()) {
			return;
		}
		Font font = minecraft.font;
		int width = lines.stream().mapToInt(font::width).max().orElse(0);
		graphics.fill(4, 4, 4 + width + 8, 4 + lines.size() * 10 + 7, BACKGROUND);
		for (int i = 0; i < lines.size(); i++) {
			graphics.text(font, lines.get(i), 8, 8 + i * 10, WHITE);
		}
		if (shown == Shown.COMPARISON && Vectorius.upscaler().isDrawing()) {
			int middle = graphics.guiWidth() / 2;
			int y = graphics.guiHeight() * 2 / 3;
			Component with = Component.literal(Vectorius.upscaler().methodName());
			Component without = Component.translatable(KEY + "without");
			label(graphics, font, with, middle - font.width(with) - 8, y);
			label(graphics, font, without, middle + 8, y);
		}
	}

	private static void label(GuiGraphicsExtractor graphics, Font font, Component text, int x, int y) {
		graphics.fill(x - 3, y - 3, x + font.width(text) + 3, y + 11, BACKGROUND);
		graphics.text(font, text, x, y, WHITE);
	}

	private List<Component> describe(Minecraft minecraft) {
		Upscaler upscaler = Vectorius.upscaler();
		UpscaleSettings settings = upscaler.settings();
		List<Component> result = new ArrayList<>();
		result.add(Component.translatable(KEY + "fps", Math.round(1000 / times.average()), number(times.average(), 1), Math.round(1000 / times.slowest())));
		boolean generating = Vectorius.frames().isRunning();
		if (generating) {
			result.add(Vectorius.frames().isEnough() ? Component.translatable(KEY + "frames.enough", Math.round(Vectorius.frames().refresh()))
				: Vectorius.frames().cost() == 0 ? Component.translatable(KEY + "frames.plain", Math.round(shownPerSecond), Vectorius.frames().methodName())
				: Component.translatable(KEY + "frames", Math.round(shownPerSecond), Vectorius.frames().methodName(), number(Vectorius.frames().cost(), 2)));
		}
		double latency = Vectorius.latency().milliseconds();
		if (latency > 0) {
			latency += Vectorius.frames().delay();
			LatencyMode mode = Vectorius.latency().running();
			result.add(Vectorius.latency().isForced() ? Component.translatable(KEY + "latency", number(latency, 1), "XeLL")
				: mode == LatencyMode.OFF ? Component.translatable(KEY + "latency.plain", number(latency, 1))
				: Component.translatable(KEY + "latency", number(latency, 1), UpscaleScreen.name(mode)));
		}
		int width = minecraft.getWindow().getWidth();
		int height = minecraft.getWindow().getHeight();
		if (settings.method == Method.OFF || upscaler.renderWidth() == 0) {
			result.add(Component.translatable(KEY + "off"));
			result.add(Component.literal(width + "×" + height));
			return result;
		}
		result.add(Component.translatable(KEY + "upscaler", upscaler.methodName(), UpscaleScreen.name(settings.quality)));
		result.add(Component.literal(upscaler.renderWidth() + "×" + upscaler.renderHeight() + " → " + width + "×" + height + " (" + settings.scale() + " %)"));
		double cost = upscaler.timer().milliseconds();
		if (cost > 0) {
			result.add(Component.translatable(KEY + "cost", number(cost, 2)));
		}
		return result;
	}

	/** Says why there are not many more frames, and what to look for in the settings of the pack. */
	private void addFixedCost(List<Component> to) {
		double cost = FixedCost.all().milliseconds();
		if (!FixedCost.isMuch(cost, times.average())) {
			return;
		}
		to.add(Component.translatable(KEY + "fixed", number(cost, 1), Math.round(Math.min(1, cost / times.average()) * 100)).withStyle(ChatFormatting.YELLOW));
		boolean light = FixedCost.light().milliseconds() * 2 > cost;
		to.add(Component.translatable(KEY + (light ? "fixed.light" : "fixed.shadows")).withStyle(ChatFormatting.YELLOW));
	}

	/** With the comma or the point of the language of the computer. */
	private static String number(double value, int digits) {
		return String.format(Locale.getDefault(Locale.Category.FORMAT), "%." + digits + "f", value);
	}

	/** Of the last frames, in milliseconds. */
	static final class FrameTimes {
		private final double[] times = new double[1000];
		private int count;
		private int next;
		private long last;

		void clear() {
			count = 0;
			next = 0;
			last = 0;
		}

		void add(long now) {
			if (last != 0) {
				times[next] = (now - last) / 1e6;
				next = (next + 1) % times.length;
				count = Math.min(count + 1, times.length);
			}
			last = now;
		}

		/** Of the last second, so that it follows what happens. */
		double average() {
			double sum = 0;
			int taken = 0;
			while (taken < count && (sum < 1000 || taken == 0)) {
				sum += times[Math.floorMod(next - 1 - taken, times.length)];
				taken++;
			}
			return taken == 0 ? 1 : sum / taken;
		}

		/** The average of the slowest hundredth of all. */
		double slowest() {
			if (count == 0) {
				return 1;
			}
			double[] sorted = Arrays.copyOf(times, count);
			Arrays.sort(sorted);
			int slow = Math.max(1, count / 100);
			return Arrays.stream(sorted, count - slow, count).average().orElseThrow();
		}
	}
}
