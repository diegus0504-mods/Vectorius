/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.impl.client.gametest.world.TestWorldSaveImpl;
import net.minecraft.world.level.levelgen.Heightmap;

import java.nio.file.Path;

/** The places where pictures are taken. Knows nothing of Vectorius, so that other mods can be measured without it. */
final class TestScene {
	private TestScene() {
	}

	static void build(TestSingleplayerContext world) {
		var server = world.getServer();
		server.runCommand("gamemode spectator @a");
		server.runCommand("time set 3000");
		server.runCommand("gamerule advance_time false");
		server.runCommand("gamerule spawn_mobs false");
		server.runCommand("gamerule random_tick_speed 0");
		server.runCommand("tp @a 0.5 -58 -6 0 8");
		world.getConnection().waitForChunksRender();
		String[] blocks = {"bricks", "oak_planks", "chiseled_stone_bricks", "bookshelf", "crafting_table", "oak_log", "mossy_cobblestone", "glass", "iron_bars", "oak_leaves[persistent=true]"};
		for (int i = 0; i < blocks.length; i++) {
			int x = -14 + i * 3;
			int z = 4 + i * 5 % 13;
			server.runCommand("fill %d -60 %d %d -57 %d %s".formatted(x, z, x + 1, z + 1, blocks[i]));
		}
		for (int row = 0; row < 4; row++) {
			int z = 2 + row * 12;
			server.runCommand("fill -30 -60 %d 30 -60 %d oak_fence".formatted(z, z));
		}
		server.runCommand("fill -30 -60 20 30 -54 20 ladder[facing=north]");
		server.runCommand("fill -40 -60 26 40 -60 34 short_grass");
		for (int x = -36; x < 36; x += 9) {
			server.runCommand("fill %d -60 44 %d -54 44 spruce_log".formatted(x, x));
			server.runCommand("fill %d -56 42 %d -52 46 spruce_leaves[persistent=true]".formatted(x - 2, x + 2));
		}
		String[] mobs = {"husk", "sheep", "creeper", "spider", "cow", "villager"};
		for (int i = 0; i < mobs.length; i++) {
			server.runCommand("summon %s %d -60 1 {NoAI:1b,Silent:1b,PersistenceRequired:1b}".formatted(mobs[i], -8 + i * 3));
		}
		world.getConnection().waitForChunksRender();
	}

	/** Whatever the game made there, and some animals. */
	static void natural(ClientGameTestContext context, TestSingleplayerContext world) {
		var server = world.getServer();
		for (String command : new String[] {"gamemode spectator @a", "time set 3000", "gamerule advance_time false", "gamerule spawn_mobs false", "gamerule random_tick_speed 0",
			"gamerule advance_weather false", "weather clear", "tp @a 0.5 200 0.5 0 8", "kill @e[type=!player]"}) {
			server.runCommand(command);
		}
		context.waitTicks(100);
		world.getConnection().waitForChunksRender();
		String[] mobs = {"husk", "sheep", "creeper", "spider", "cow", "villager"};
		for (int i = 0; i < mobs.length; i++) {
			int x = -8 + i * 3;
			server.runCommand("summon %s %d %d 8 {NoAI:1b,Silent:1b,PersistenceRequired:1b}".formatted(mobs[i], x, height(context, x, 8)));
		}
		int y = height(context, 0, 0) + 2;
		context.runOnClient(mc -> FramePath.setHome(0.5, y, 0.5));
		server.runCommand("tp @a 0.5 %d 0.5 0 8".formatted(y));
	}

	/**
	 * -Pmap=folder: a world made by others to measure with, already in this version. The view is x,y,z,yaw,pitch in
	 * -Pview; by default, the sign of "Minecraft Benchmark v3" that says where to stand and where to look.
	 */
	static TestSingleplayerContext map(ClientGameTestContext context) {
		TestSingleplayerContext world = new TestWorldSaveImpl(context, Path.of("saves", "map")).open();
		var server = world.getServer();
		String[] view = System.getProperty("vectorius.test.view", "14.5,82,210.5,131,8").split(",");
		for (String command : new String[] {"gamemode spectator @a", "time set 3000", "gamerule advance_time false", "gamerule spawn_mobs false", "gamerule random_tick_speed 0",
			"gamerule advance_weather false", "weather clear", "tp @a " + String.join(" ", view)}) {
			server.runCommand(command);
		}
		context.runOnClient(mc -> {
			mc.options.renderDistance().set(16);
			FramePath.setHome(Double.parseDouble(view[0]), Double.parseDouble(view[1]), Double.parseDouble(view[2]));
			FramePath.setView(Float.parseFloat(view[3]), Float.parseFloat(view[4]));
		});
		// Its machines never stop, so there is always some chunk to draw again.
		context.waitTicks(400);
		return world;
	}

	private static int height(ClientGameTestContext context, int x, int z) {
		return context.computeOnClient(mc -> mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z));
	}
}
