/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.vectorius.Vectorius;
import dev.vectorius.compat.Loader;
import dev.vectorius.render.ReactiveProbe;
import dev.vectorius.render.ReprojectionProbe;
import dev.vectorius.render.TranslucencyProbe;
import dev.vectorius.render.VelocityRenderer;
import dev.vectorius.upscale.UpscaleSettings;
import dev.vectorius.render.WavingProbe;
import dev.vectorius.render.ReprojectionProbe.ColorSample;
import dev.vectorius.render.ReprojectionProbe.Sample;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.ObjIntConsumer;
import java.util.function.ToDoubleFunction;
import java.util.function.ToIntFunction;

/** Moves the camera around a static scene and checks the vectors against the real previous frame. */
public final class CameraVelocityTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("VectoriusTest");
	private static final int TICKS = 30;
	/** Same scene and camera path with Vectorius off: if this crashes too, it is not ours. */
	private static final boolean SHADER = Boolean.getBoolean("vectorius.test.shader");
	/** Resource packs and mods may bring their own clouds and rain. */
	private static final boolean REPLACED = !System.getProperty("vectorius.test.packs", "").isEmpty()
		|| Stream.of("betterclouds", "immersivevfx", "particlerain").anyMatch(Loader::isLoaded);
	private static final boolean CONTROL = Boolean.getBoolean("vectorius.test.control");

	private final ReprojectionProbe probe = new ReprojectionProbe();
	private final ReprojectionProbe behindProbe = new ReprojectionProbe();
	private final ReprojectionProbe handProbe = new ReprojectionProbe();
	private final TranslucencyProbe translucencyProbe = new TranslucencyProbe();
	private final ReactiveProbe reactiveProbe = new ReactiveProbe();
	private final WavingProbe wavingProbe = new WavingProbe();
	private List<ReactiveProbe.Sample> lastReactive = List.of();
	private static final boolean ONLY_GROUND = "ground".equals(System.getProperty("vectorius.test.scenes"));
	private static final boolean ONLY_SKY = "sky".equals(System.getProperty("vectorius.test.scenes"));

	private static final boolean ONLY_WAVING = "waving".equals(System.getProperty("vectorius.test.scenes"));

	private static final boolean ONLY_EFFECTS = "effects".equals(System.getProperty("vectorius.test.scenes"));

	private record Result(double with, double without, double pushed, double hidden, double hand, double speed,
		double objects, double geometryOnly, double objectColor, double newborn, double objectShare, Hand firstPerson) {
	}

	/** Every pixel of the hand must belong to geometry that was followed. */
	private record Hand(double right, double geometryOnly, double newborn, double uncovered, double color, long pixels) {
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		String backend = context.computeOnClient(mc -> RenderSystem.getDevice().getDeviceInfo().backendName());
		LOG.info("RESULT backend: {}", backend);
		String wanted = System.getProperty("vectorius.test.backend");
		require(wanted == null || wanted.equalsIgnoreCase(backend), "wanted " + wanted + " but the game chose " + backend);
		boolean upscaled = upscaled();
		if (upscaled) {
			// The level keeps the size it has in the other runs: in a smaller one the probes cannot tell far blocks apart.
			float ratio = Vectorius.upscaler().settings().ratio();
			var size = context.computeOnClient(mc -> new int[] {mc.getWindow().getWidth(), mc.getWindow().getHeight()});
			context.getInput().resizeWindow(Math.round(size[0] * ratio), Math.round(size[1] * ratio));
		}
		// Without shaders the hand is drawn after upscaling, with all the pixels, and needs no vectors.
		boolean hand = !Boolean.getBoolean("vectorius.test.nohand") && (!upscaled || Boolean.getBoolean("vectorius.test.shader"));
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			var server = world.getServer();
			// Iris draws the hand into the level depth; spectator has no hand, which tells both effects apart.
			server.runCommand("gamemode " + (Boolean.getBoolean("vectorius.test.nohand") ? "spectator" : "creative") + " @a");
			server.runCommand("time set noon");
			for (int i = 0; i < 8; i++) {
				int x = -14 + i * 4;
				int z = 8 + (i * 7) % 19;
				server.runCommand("fill %d -60 %d %d %d %d %s".formatted(x, z, x + 1, -56 + i % 4, z + 1,
					i % 2 == 0 ? "bricks" : "oak_planks"));
			}
			server.runCommand("tp @a 0.5 -58 0.5 0 5");
			context.runOnClient(mc -> mc.player.getAbilities().flying = true);
			world.getConnection().waitForChunksRender();
			context.waitTicks(20);
			context.runOnClient(mc -> {
				Vectorius.renderer().setEnabled(!CONTROL);
				Vectorius.renderer().setObjects(!Boolean.getBoolean("vectorius.test.noobjects"));
				Vectorius.renderer().setProbes(new VelocityRenderer.Probes(probe, behindProbe, handProbe, translucencyProbe, reactiveProbe, wavingProbe));
				Vectorius.renderer().setShaderMotion(!Boolean.getBoolean("vectorius.test.nowaving"));
				Vectorius.renderer().setClouds(!Boolean.getBoolean("vectorius.test.noclouds"));
			});

			if (ONLY_SKY) {
				// These paint them without depth, which is what the test of the painted clouds is for.
				if (!Loader.isLoaded("immersivevfx")) {
					requireClouds(measureClouds(context, world));
				}
				measureWeather(context, world);
				return;
			}
			if (ONLY_EFFECTS) {
				for (Result result : measureEffects(context, world)) {
					require(result.objectShare > 0.01, "nothing moving was on screen, so nothing was tested");
					// Leaves, particles and hats are full of edges thinner than a pixel, there in one frame and gone in the next.
					require(result.objects >= 0.998 && result.with >= 0.999, "moving objects do not land on their previous position");
				}
				return;
			}
			if (ONLY_WAVING) {
				measureWaving(context, world);
				return;
			}
			Result still = measure(context, "still", (player, tick) -> { });
			Result turn = measure(context, "turn", (player, tick) -> {
				player.setYRot(player.getYRot() + (tick < TICKS / 2 ? 2.0F : -2.0F));
				player.setXRot(5 + (float) Math.sin(tick * 0.4) * 6);
			});
			Result move = measure(context, "move", (player, tick) ->
				player.setPos(player.getX() + 0.15, player.getY() + 0.03, player.getZ() + 0.2));

			List<Result> sky = ONLY_GROUND ? List.of() : measureClouds(context, world);
			if (!ONLY_GROUND) {
				measureWeather(context, world);
			}
			List<Result> objects = measureObjects(context, world);
			List<Result> through = measureTranslucent(context, world);
			Result walking = measureHand(context, world);
			if (SHADER && !ONLY_GROUND) {
				measureWaving(context, world);
			}
			context.runOnClient(mc -> Vectorius.renderer().setDebug(true));
			context.runOnClient(mc -> mc.player.setYRot(mc.player.getYRot() + 6));
			context.takeScreenshot("velocity-debug");
			context.runOnClient(mc -> {
				Vectorius.renderer().setDebug(false);
				Vectorius.renderer().setProbes(null);
			});
			context.takeScreenshot("scene");
			if (CONTROL) {
				LOG.info("RESULT control run finished");
				return;
			}

			require(turn.speed > 1 && move.speed > 0.2, "the camera did not move, so nothing was tested");
			require(still.speed < 0.05, "a still camera must give still vectors");
			require(turn.without < 0.5, "the control without vectors passes too, so the probe proves nothing");
			requireClouds(sky);
			for (Result result : objects) {
				require(result.objectShare > 0.01, "nothing moving was on screen, so nothing was tested");
				require(result.objects >= 0.999 && result.with >= 0.999, "moving objects do not land on their previous position");
				require(result.geometryOnly < 0.005, "too much excused as discarded by the shader");
				require(result.newborn < 0.01, "too much of the screen excused as new");
			}
			for (Result result : through) {
				require(result.objectShare > 0.01, "nothing moving behind the glass or water");
				require(result.objects >= 0.999 && result.with >= 0.999, "what is behind translucents does not land on its previous position");
			}
			for (Result result : List.of(turn, walking)) {
				if (hand) {
					require(result.firstPerson.pixels > 100_000, "no hand on screen, so it was not tested");
				}
				require(result.firstPerson.right >= 0.999, "the hand does not land on its previous position");
				require(result.firstPerson.uncovered < 0.001, "part of the hand is not followed");
				require(result.firstPerson.geometryOnly < 0.005, "too much of the hand excused as discarded by the shader");
				require(result.firstPerson.newborn < 0.01, "too much of the hand excused as new");
			}
			for (Result result : List.of(still, turn, move)) {
				// A pack's own TAA jitter moves the image under the vectors: turn it off to measure.
				require(result.with >= 0.999, "vectors do not land on the previous frame");
				require(result.pushed < 0.5, "vectors 2 px off pass too, so the probe is not precise enough");
				require(result.hidden < 0.01, "too many positions excused as hidden");
				require(result.hand > 0.98, "the hand is not where its vectors say");
			}
		}
	}

	/** Among the clouds, with a wind strong enough for a wrong vector to show. */
	private List<Result> measureClouds(ClientGameTestContext context, TestSingleplayerContext world) {
		var server = world.getServer();
		server.runCommand("weather clear");
		server.runCommand("tp @a 0.5 184 0.5 40 -20");
		context.runOnClient(mc -> {
			mc.player.getAbilities().flying = true;
			// Tests start without clouds.
			mc.options.cloudStatus().set(CloudStatus.FANCY);
		});
		world.getConnection().waitForChunksRender();
		Wind.strength = 400;
		context.waitTicks(20);
		List<Result> results = new ArrayList<>();
		context.takeScreenshot("clouds");
		results.add(measure(context, "clouds", (player, tick) -> { }));
		results.add(measure(context, "clouds-move", (player, tick) -> {
			player.setPos(player.getX() + 0.4, player.getY() + 0.05, player.getZ() + 0.3);
			player.setYRot(player.getYRot() + 1);
		}));
		server.runCommand("tp @a 0.5 199 0.5 40 25");
		context.waitTicks(5);
		results.add(measure(context, "clouds-above", (player, tick) -> player.setPos(player.getX() - 0.3, player.getY(), player.getZ() + 0.3)));
		// Towards the horizon a flat sheet is thinner than a pixel, and depth says nothing about it.
		server.runCommand("tp @a 0.5 172 0.5 40 -55");
		context.runOnClient(mc -> mc.options.cloudStatus().set(CloudStatus.FAST));
		context.waitTicks(5);
		results.add(measure(context, "clouds-flat", (player, tick) -> player.setPos(player.getX() + 0.3, player.getY(), player.getZ())));
		// They count as moving objects, and would flatter the mobs of the other scenes.
		context.runOnClient(mc -> mc.options.cloudStatus().set(CloudStatus.OFF));
		Wind.strength = 1;
		return results;
	}

	private static void requireClouds(List<Result> sky) {
		for (Result result : sky) {
			// Many packs replace them with their own, which nobody can follow by geometry.
			// Better Clouds draws them into the level, and they drift too slowly to need more than the vector of the camera.
			boolean replaced = Loader.isLoaded("betterclouds");
			require(SHADER || replaced || result.objectShare > 0.05, "no clouds on screen");
			// Packs that move them show faces the game did not expect to be seen, which come and go.
			require(replaced || result.objects >= (REPLACED ? 0.997 : 0.999), "clouds do not land on their previous position");
		}
	}

	private void measureWeather(ClientGameTestContext context, TestSingleplayerContext world) {
		var server = world.getServer();
		server.runCommand("tp @a 0.5 -58 0.5 0 5");
		world.getConnection().waitForChunksRender();
		context.waitTicks(20);
		if (upscaled()) {
			measure(context, "dry", (player, tick) -> { });
		}
		measure(context, "dry-move", (player, tick) -> sway(player, tick));
		server.runCommand("weather rain");
		context.waitTicks(120);
		measure(context, "rain", (player, tick) -> { });
		context.takeScreenshot("rain");
		measure(context, "rain-move", (player, tick) -> sway(player, tick));
		server.runCommand("tp @a 0.5 -58 0.5 0 5");
		// No more than 32768 blocks at a time.
		for (int x = -32; x < 32; x += 16) {
			for (int z = -32; z < 32; z += 16) {
				server.runCommand("fillbiome %d -64 %d %d -1 %d snowy_plains".formatted(x, z, x + 15, z + 15));
			}
		}
		context.waitTicks(60);
		require(context.computeOnClient(mc -> mc.level.getBiome(mc.player.blockPosition()).value().coldEnoughToSnow(mc.player.blockPosition(), mc.level.getSeaLevel())),
			"it should be snowing here");
		measure(context, "snow", (player, tick) -> { });
		context.takeScreenshot("snow");
		measure(context, "snow-move", (player, tick) -> sway(player, tick));
		server.runCommand("weather clear");
		context.waitTicks(120);
	}

	private static void sway(LocalPlayer player, int tick) {
		player.setPos(player.getX() + 0.12, player.getY(), player.getZ() + 0.1);
		player.setYRot((float) Math.sin(tick * 0.3) * 8);
	}

	private List<Result> measureObjects(ClientGameTestContext context, TestSingleplayerContext world) {
		var server = world.getServer();
		// Away from the pillars, on open ground.
		server.runCommand("tp @a 100.5 -58.5 0.5 0 8");
		String[] mobs = {"husk", "pig", "spider", "chicken", "creeper", "horse"};
		for (int i = 0; i < mobs.length; i++) {
			server.runCommand("summon %s %f -60 %d {NoAI:1b,Silent:1b,PersistenceRequired:1b,Tags:[\"moving\"]}".formatted(mobs[i], 97 + i * 1.4, 5 + i % 3));
		}
		server.runCommand("summon item 100.5 -58.6 3.5 {NoGravity:1b,PickupDelay:32767,Age:-32768,Item:{id:\"diamond_sword\"}}");
		server.runCommand("setblock 98 -60 4 enchanting_table");
		server.runCommand("setblock 103 -60 4 red_banner");
		world.getConnection().waitForChunksRender();
		context.waitTicks(20);
		Result still = measure(context, "objects", (player, tick) -> { }, tick -> animate(world, tick, true));
		// Turning changes the light on a face, so only sliding mobs can be compared by color.
		Result sliding = measure(context, "objects-slide", (player, tick) -> { }, tick -> animate(world, tick, false));
		Result turning = measure(context, "objects-turn", (player, tick) -> player.setYRot((float) Math.sin(tick * 0.3) * 12), tick -> animate(world, tick, true));
		context.takeScreenshot("objects");
		// Packs relight every frame, which adds color error of its own.
		require(sliding.objectColor < (SHADER ? 0.75 : 0.6), "object vectors 2 px off fit the picture almost as well");
		return List.of(still, sliding, turning, measureBlocks(context, world), measureGear(context, world));
	}

	/** What makes other mods add something of their own: leaves, falling water, lava, explosions, rain and mobs that decide where to go. */
	private List<Result> measureEffects(ClientGameTestContext context, TestSingleplayerContext world) {
		var server = world.getServer();
		server.runCommand("gamerule mob_griefing false");
		server.runCommand("tp @a 300.5 -57.5 -4.5 0 8");
		context.waitTicks(40);
		world.getConnection().waitForChunksRender();
		for (int i = 0; i < 3; i++) {
			int x = 291 + i * 4;
			server.runCommand("fill %d -60 9 %d -57 9 oak_log".formatted(x, x));
			server.runCommand("fill %d -57 8 %d -55 10 %s[persistent=true]".formatted(x - 1, x + 1, i == 1 ? "cherry_leaves" : "oak_leaves"));
		}
		// Water that falls into a pool, and lava next to a fire.
		server.runCommand("fill 304 -60 9 309 -54 10 stone");
		server.runCommand("fill 303 -61 3 308 -61 8 water");
		server.runCommand("setblock 306 -54 8 water");
		server.runCommand("fill 310 -61 4 312 -61 7 lava");
		server.runCommand("setblock 301 -60 7 campfire");
		server.runCommand("setblock 299 -60 7 torch");
		server.runCommand("setblock 297 -60 6 spawner");
		server.runCommand("setblock 295 -60 5 red_banner");
		server.runCommand("setblock 294 -60 5 chest");
		String[] mobs = {"slime", "cow", "chicken", "wolf", "blaze", "allay", "axolotl", "zombified_piglin"};
		for (int i = 0; i < mobs.length; i++) {
			server.runCommand("summon %s %d -60 %d {Silent:1b,PersistenceRequired:1b,Invulnerable:1b,Size:1}".formatted(mobs[i], 295 + i * 2, 3 + i % 3));
		}
		server.runCommand("summon mannequin 298.5 -60 2 {equipment:{mainhand:{id:torch},chest:{id:elytra}}}");
		context.waitTicks(60);
		IntConsumer happenings = tick -> {
			if (tick % 5 == 0) {
				server.runCommand("summon item %f -56 %d {PickupDelay:32767,Item:{id:\"%s\"},Motion:[0.05,0.2,0.05]}".formatted(296.5 + tick / 5, 2 + tick % 2, tick % 10 == 0 ? "diamond_sword" : "stone"));
			}
			if (tick == 12) {
				server.runCommand("summon creeper 302 -60 11 {Fuse:0,ignited:1b,ExplosionRadius:1b}");
			}
			if (tick % 7 == 0) {
				server.runCommand("damage @e[type=cow,limit=1] 0.01");
				server.runCommand("setblock 300 -60 4 stone");
				server.runCommand("setblock 300 -60 4 air destroy");
			}
		};
		SpriteAnimation.frozen = !Boolean.getBoolean("vectorius.test.animated");
		List<Result> results = new ArrayList<>();
		results.add(measure(context, "effects", (player, tick) -> { }, happenings));
		context.takeScreenshot("effects");
		ObjIntConsumer<LocalPlayer> around = (player, tick) -> {
			player.setPos(player.getX() + (tick < TICKS / 2 ? 0.1 : -0.1), player.getY(), player.getZ());
			player.setYRot((float) Math.sin(tick * 0.3) * 6);
		};
		results.add(measure(context, "effects-move", around, happenings));
		server.runCommand("weather rain");
		context.waitTicks(80);
		results.add(measure(context, "effects-wet", (player, tick) -> { }, happenings));
		context.takeScreenshot("effects-wet");
		results.add(measure(context, "effects-wet-move", around, happenings));
		return results;
	}

	/** Everyone holds and wears something, in the middle of every kind of particle. */
	private Result measureGear(ClientGameTestContext context, TestSingleplayerContext world) {
		var server = world.getServer();
		server.runCommand("kill @e[type=!player]");
		server.runCommand("tp @a 100.5 -58.5 79.5 0 8");
		String glint = "components:{enchantment_glint_override:true}";
		String armor = "head:{id:%1$s_helmet},chest:{id:%1$s_chestplate,%2$s},legs:{id:%1$s_leggings},feet:{id:%1$s_boots}";
		String diamond = armor.formatted("diamond", glint);
		String gold = armor.formatted("golden", glint);
		String[] wearers = {
			"zombie {equipment:{mainhand:{id:diamond_sword,%s},offhand:{id:shield},%s}".formatted(glint, diamond),
			"mannequin {equipment:{mainhand:{id:trident},offhand:{id:torch},%s}".formatted(gold),
			"skeleton {equipment:{mainhand:{id:bow},head:{id:carved_pumpkin}}",
			"mannequin {equipment:{mainhand:{id:grass_block},offhand:{id:diamond_pickaxe,%s},chest:{id:elytra}}".formatted(glint),
			"piglin {IsImmuneToZombification:1b,equipment:{mainhand:{id:crossbow},%s}".formatted(armor.formatted("netherite", glint)),
			"armor_stand {ShowArms:1b,equipment:{mainhand:{id:iron_axe},%s}".formatted(armor.formatted("iron", glint)),
			"fox {equipment:{mainhand:{id:apple}}",
			"horse {Tame:1b,equipment:{body:{id:diamond_horse_armor},saddle:{id:saddle}}",
		};
		for (int i = 0; i < wearers.length; i++) {
			String[] parts = wearers[i].split(" ", 2);
			server.runCommand("summon %s %f -60 %d %s,NoAI:1b,Silent:1b,PersistenceRequired:1b,Tags:[\"moving\"]}"
				.formatted(parts[0], 97 + i * 1.1, 84 + i % 3, parts[1]));
		}
		world.getConnection().waitForChunksRender();
		context.waitTicks(20);
		SpriteAnimation.frozen = true;
		context.waitTicks(5);
		Result result = measureGear(context, world, "objects-gear");
		context.takeScreenshot("gear");
		// For information: how much the changing pictures alone account for.
		SpriteAnimation.frozen = false;
		measureGear(context, world, "objects-gear-animated");
		return result;
	}

	private Result measureGear(ClientGameTestContext context, TestSingleplayerContext world, String name) {
		return measure(context, name, (player, tick) -> player.setYRot((float) Math.sin(tick * 0.3) * 5), tick -> {
			for (int i = 0; i < 6; i++) {
				int kind = (tick * 6 + i) % PARTICLES.length;
				// The first ones fill several blocks each: behind the mobs, one at a time.
				boolean huge = kind < 4;
				world.getServer().runCommand("particle %s %f %f %d 0.15 0.3 0.4 0.03 %d force"
					.formatted(PARTICLES[kind], 97 + kind % 10 * 0.8, -59.5 + kind / 10 * 0.8, huge ? 92 : 85, huge ? 1 : 3));
			}
			world.getServer().runOnServer(ignored -> {
				int i = 0;
				for (Entity entity : world.getConnection().getServerLevel().getAllEntities()) {
					if (entity.entityTags().contains("moving")) {
						double angle = tick * 0.4 + i;
						entity.setPos(97 + i * 1.1 + Math.cos(angle) * 0.4, -60, 84 + i % 3 + Math.sin(angle) * 0.4);
						entity.setYRot(180 + (float) Math.sin(angle) * 40);
						entity.setYHeadRot(180 + (float) Math.sin(angle) * 60);
						if (entity instanceof LivingEntity living && (tick + i) % 8 == 0) {
							living.swing(i % 2 == 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
						}
						i++;
					}
				}
			});
		});
	}

	private static final String[] PARTICLES = {
		"explosion", "gust", "sweep_attack", "campfire_cosy_smoke", "flame", "soul_fire_flame", "smoke", "large_smoke", "cloud", "crit", "enchanted_hit", "heart", "angry_villager", "happy_villager",
		"note", "portal", "end_rod", "witch", "lava", "bubble_pop", "splash", "snowflake", "cherry_leaves", "totem_of_undying",
		"dust{color:[1.0,0.2,0.2],scale:1.5}", "block{block_state:\"stone\"}", "item{item:\"diamond\"}", "electric_spark", "glow", "sculk_soul", "firework", "dripping_honey", "enchant", "wax_on", "squid_ink",
	};

	/** The hand: walking, turning, hitting and changing items. */
	private Result measureHand(ClientGameTestContext context, TestSingleplayerContext world) {
		String[] items = {"air", "diamond_sword", "stone", "bow", "ice", "filled_map", "trident", "torch"};
		var server = world.getServer();
		server.runCommand("kill @e[type=!player]");
		server.runCommand("tp @a 140.5 -60 0.5 0 5");
		context.runOnClient(mc -> mc.player.getAbilities().flying = false);
		context.waitTicks(20);
		context.getInput().holdKey(options -> options.keyUp);
		Result result = measure(context, "hand", (player, tick) -> {
			player.setYRot((float) Math.sin(tick * 0.4) * 25);
			if (tick % 7 == 3) {
				player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
			}
		}, tick -> {
			if (tick % 15 == 0) {
				server.runCommand("item replace entity @a weapon.mainhand with " + items[tick / 15]);
				server.runCommand("item replace entity @a weapon.offhand with " + (tick / 15 % 2 == 0 ? "shield" : "air"));
			}
		}, items.length * 15);
		context.takeScreenshot("hand");
		context.getInput().releaseKey(options -> options.keyUp);
		return result;
	}

	/** Walls and mobs seen through colored glass, slime and ice, and a pool with mobs inside. */
	private List<Result> measureTranslucent(ClientGameTestContext context, TestSingleplayerContext world) {
		var server = world.getServer();
		String[] walls = {"red_stained_glass", "light_blue_stained_glass", "tinted_glass", "slime_block", "ice", "honey_block", "white_stained_glass_pane"};
		String[] mobs = {"husk", "pig", "creeper", "sheep", "villager", "cow"};
		server.runCommand("kill @e[type=!player]");
		server.runCommand("tp @a 180.5 -59.5 0.5 0 3");
		context.runOnClient(mc -> mc.player.getAbilities().flying = true);
		for (int i = 0; i < walls.length; i++) {
			server.runCommand("fill %d -60 6 %d -58 6 %s".formatted(174 + i * 2, 175 + i * 2, walls[i]));
		}
		for (int x = 170; x < 192; x += 3) {
			server.runCommand("fill %d -60 11 %d -57 11 %s".formatted(x, x, x % 2 == 0 ? "bricks" : "oak_planks"));
		}
		for (int i = 0; i < mobs.length; i++) {
			server.runCommand("summon %s %d -60 8 {NoAI:1b,Silent:1b,PersistenceRequired:1b,Tags:[\"moving\"]}".formatted(mobs[i], 175 + i * 2));
		}
		world.getConnection().waitForChunksRender();
		context.waitTicks(20);
		List<Result> results = new ArrayList<>();
		results.add(measureBehind(context, "glass", player -> { }, tick -> circle(world, tick, 175, -60, 8.4)));
		results.add(measureBehind(context, "glass-move", player -> player.setPos(player.getX() + (player.getX() > 181.5 ? -1 : 0) + 0.12, player.getY(), player.getZ()),
			tick -> circle(world, tick, 175, -60, 8.4)));
		context.takeScreenshot("glass");

		server.runCommand("kill @e[type=!player]");
		server.runCommand("tp @a 210.5 -57 -1.5 0 32");
		server.runCommand("fill 200 -62 1 220 -61 12 water");
		for (int x = 200; x <= 220; x += 2) {
			server.runCommand("fill %d -63 1 %d -63 12 %s".formatted(x, x, x % 4 == 0 ? "bricks" : "oak_planks"));
		}
		for (int i = 0; i < mobs.length; i++) {
			server.runCommand("summon %s %d -62 6 {NoAI:1b,Silent:1b,PersistenceRequired:1b,Invulnerable:1b,Tags:[\"moving\"]}".formatted(i % 2 == 0 ? "drowned" : "turtle", 205 + i * 2));
		}
		world.getConnection().waitForChunksRender();
		context.waitTicks(20);
		results.add(measureBehind(context, "water", player -> { }, tick -> circle(world, tick, 205, -62, 5)));
		results.add(measureBehind(context, "water-move", player -> player.setPos(player.getX() + 0.12, player.getY(), player.getZ() + 0.05),
			tick -> circle(world, tick, 205, -62, 5)));
		context.takeScreenshot("water");
		return results;
	}

	private static void circle(TestSingleplayerContext world, int tick, double x, double y, double z) {
		world.getServer().runOnServer(ignored -> {
			int i = 0;
			for (Entity entity : world.getConnection().getServerLevel().getAllEntities()) {
				if (entity.entityTags().contains("moving")) {
					double angle = tick * 0.4 + i;
					entity.setPos(x + i * 2 + Math.cos(angle) * 0.6, y, z + Math.sin(angle) * 0.6);
					entity.setYRot((float) Math.toDegrees(angle));
					entity.setYHeadRot((float) Math.toDegrees(angle));
					i++;
				}
			}
		});
	}

	/** Checks the vectors of what is behind, and compares the chosen ones with always taking one or the other. */
	private Result measureBehind(ClientGameTestContext context, String name, Consumer<LocalPlayer> step, IntConsumer server) {
		measure(context, name, (player, tick) -> step.accept(player), server);
		List<TranslucencyProbe.Sample> samples = translucencyProbe.drain().stream().filter(sample -> sample.different() > 0).toList();
		require(!samples.isEmpty(), "nothing translucent with two different vectors in " + name);
		double pixels = samples.stream().mapToInt(TranslucencyProbe.Sample::different).asLongStream().sum();
		double surface = samples.stream().mapToDouble(TranslucencyProbe.Sample::surface).sum() / pixels * 255;
		double behind = samples.stream().mapToDouble(TranslucencyProbe.Sample::behind).sum() / pixels * 255;
		double chosen = samples.stream().mapToDouble(TranslucencyProbe.Sample::chosen).sum() / pixels * 255;
		LOG.info(String.format(Locale.ROOT, "RESULT %s translucent: color error surface %.2f, behind %.2f, chosen %.2f, ideal %.2f; behind chosen %.0f%%, two vectors on %.1f%% of the screen",
			name, surface, behind, chosen, samples.stream().mapToDouble(TranslucencyProbe.Sample::best).sum() / pixels * 255,
			samples.stream().mapToInt(TranslucencyProbe.Sample::choseBehind).asLongStream().sum() / pixels * 100,
			pixels / samples.size() / (ReprojectionProbe.WIDTH * ReprojectionProbe.HEIGHT) * 100));
		require(CONTROL || chosen <= Math.min(surface, behind), "a fixed choice explains the picture better than the chosen vectors");
		return evaluate(behindProbe, name + "-behind", TICKS);
	}

	/** Plants, leaves and water, which only the shader pack moves. */
	private void measureWaving(ClientGameTestContext context, TestSingleplayerContext world) {
		var server = world.getServer();
		server.runCommand("kill @e[type=!player]");
		// The hand hides plants, and this probe knows nothing about hands.
		server.runCommand("gamemode spectator @a");
		server.runCommand("tp @a 260.5 -58.5 0.5 0 12");
		world.getConnection().waitForChunksRender();
		context.waitTicks(20);
		String[] plants = {"short_grass", "poppy", "tall_grass", "wheat[age=7]", "fern", "sunflower", "oxeye_daisy", "dead_bush", "azure_bluet", "sugar_cane"};
		for (int z = 4; z < 9; z++) {
			for (int x = 250; x <= 270; x++) {
				String plant = plants[(x * 7 + z * 3) % plants.length];
				if (plant.startsWith("wheat")) {
					server.runCommand("setblock %d -61 %d farmland".formatted(x, z));
				} else if (plant.equals("sugar_cane")) {
					server.runCommand("setblock %d -61 %d grass_block".formatted(x, z));
					server.runCommand("setblock %d -61 %d water".formatted(x, z + 1));
				}
				server.runCommand("setblock %d -60 %d %s".formatted(x, z, plant));
				if (plant.equals("tall_grass") || plant.equals("sunflower")) {
					server.runCommand("setblock %d -59 %d %s[half=upper]".formatted(x, z, plant));
				}
			}
		}
		server.runCommand("fill 250 -60 11 270 -56 13 oak_leaves[persistent=true]");
		server.runCommand("fill 256 -60 10 262 -57 10 vine[south=true]");
		world.getConnection().waitForChunksRender();
		ShaderClock.strength = 20;
		context.waitTicks(20);
		List<WavingResult> results = new ArrayList<>();
		results.add(measureWaving(context, "plants", (player, tick) -> { }));
		context.takeScreenshot("plants");
		results.add(measureWaving(context, "plants-move", CameraVelocityTest::sway));

		server.runCommand("tp @a 300.5 -58 -1.5 0 22");
		world.getConnection().waitForChunksRender();
		context.waitTicks(20);
		server.runCommand("fill 288 -62 1 312 -61 20 water");
		world.getConnection().waitForChunksRender();
		context.waitTicks(20);
		results.add(measureWaving(context, "waves", (player, tick) -> { }));
		context.takeScreenshot("waves");
		results.add(measureWaving(context, "waves-move", CameraVelocityTest::sway));
		ShaderClock.strength = 1;
		for (WavingResult result : results) {
			require(result.all >= 0.999, "waving terrain does not land on its previous position");
			// Some packs leave plants or water still.
			// A blade seen from its edge may not have had a single pixel in the last frame, and nothing tells.
			require(result.share < 0.01 || result.moving >= 0.998, "what waves does not land on its previous position");
			require(result.excused < 0.1, "too much of what waves excused as hidden");
			require(result.share < 0.01 || result.without < 0.9, "the control without waving passes too, so the probe proves nothing");
		}
	}

	private record WavingResult(double all, double moving, double without, double share, double excused) {
	}

	private WavingResult measureWaving(ClientGameTestContext context, String name, ObjIntConsumer<LocalPlayer> step) {
		wavingProbe.drain();
		measure(context, name, step);
		List<WavingProbe.Sample> samples = wavingProbe.drain();
		if (samples.isEmpty()) {
			LOG.info("RESULT {} waving: the pack moves nothing", name);
			return new WavingResult(1, 1, 0, 0, 0);
		}
		ToDoubleFunction<ToIntFunction<WavingProbe.Sample>> sum = value -> samples.stream().mapToInt(value).asLongStream().sum();
		double checked = sum.applyAsDouble(WavingProbe.Sample::checked);
		double moving = sum.applyAsDouble(WavingProbe.Sample::moving);
		double visible = moving - sum.applyAsDouble(WavingProbe.Sample::movingHidden);
		double translucent = sum.applyAsDouble(WavingProbe.Sample::translucent);
		WavingResult result = new WavingResult(sum.applyAsDouble(WavingProbe.Sample::right) / (checked - sum.applyAsDouble(WavingProbe.Sample::hidden)),
			sum.applyAsDouble(WavingProbe.Sample::movingRight) / visible, sum.applyAsDouble(WavingProbe.Sample::movingWithout) / moving,
			moving / samples.size() / (ReprojectionProbe.WIDTH * ReprojectionProbe.HEIGHT), moving == 0 ? 0 : 1 - visible / moving);
		LOG.info(String.format(Locale.ROOT, "RESULT %s waving: right %.3f%%, moving %.3f%% (hidden before %.2f%%, too fine %.2f%%, without %.1f%%, pushed 2px %.1f%%), water %.3f%% of %.1f%%, moving on %.1f%% of the screen, checked %.1f%%, %d frames, worst %s",
			name, result.all * 100, result.moving * 100, (moving - visible) / moving * 100, sum.applyAsDouble(WavingProbe.Sample::fine) / moving * 100, result.without * 100, sum.applyAsDouble(WavingProbe.Sample::movingPushed) / moving * 100,
			sum.applyAsDouble(WavingProbe.Sample::translucentRight) / translucent * 100, translucent / moving * 100, result.share * 100,
			checked / samples.size() / (ReprojectionProbe.WIDTH * ReprojectionProbe.HEIGHT) * 100, samples.size(),
			samples.stream().filter(sample -> sample.moving() > 500).map(sample -> sample.movingRight() * 100.0 / (sample.moving() - sample.movingHidden())).sorted().limit(4)
				.map(value -> String.format(Locale.ROOT, "%.1f", value)).toList()));
		saveMap(name + "-waving", samples.stream().max(Comparator.comparingInt(sample -> sample.checked() - sample.right() - sample.hidden())).orElseThrow().map());
		return result;
	}

	/** Leashes, falling blocks and pistons, which are drawn in other ways than mobs. */
	private Result measureBlocks(ClientGameTestContext context, TestSingleplayerContext world) {
		var server = world.getServer();
		server.runCommand("kill @e[tag=moving]");
		server.runCommand("tp @a 100.5 -58.5 40.5 0 8");
		for (int i = 0; i < 3; i++) {
			int x = 98 + i * 2;
			server.runCommand("setblock %d -59 44 oak_fence".formatted(x - 1));
			server.runCommand("setblock %d -60 44 oak_fence".formatted(x - 1));
			server.runCommand("summon pig %d -60 44 {NoAI:1b,Silent:1b,PersistenceRequired:1b,Tags:[\"leashed\"],leash:[I;%d,-59,44]}".formatted(x, x - 1));
			server.runCommand("setblock %d -60 48 sticky_piston[facing=up]".formatted(x));
			server.runCommand("setblock %d -59 48 bricks".formatted(x));
		}
		world.getConnection().waitForChunksRender();
		context.waitTicks(20);
		for (int i = 0; i < 3; i++) {
			// The server rarely sends where these are: they only move if the client moves them on its own.
			server.runCommand("summon falling_block %f -55 47 {Time:1,NoGravity:1b,Motion:[0.0,%s,0.0]}"
				.formatted(98.5 + i * 2, i % 2 == 0 ? "-0.15" : "-0.1"));
		}
		Result result = measure(context, "objects-blocks", (player, tick) -> { }, tick -> {
			// Powered from below the ground: a block that pops up in view has no past to check.
			if (tick % 10 == 0) {
				world.getServer().runCommand("fill 98 -61 48 102 -61 48 " + (tick % 20 == 0 ? "redstone_block" : "dirt"));
			}
			world.getServer().runOnServer(ignored -> {
				int i = 0;
				for (Entity entity : world.getConnection().getServerLevel().getAllEntities()) {
					double angle = tick * 0.5 + i;
					if (entity.entityTags().contains("leashed")) {
						entity.setPos(98.3 + i++ % 3 * 2 + Math.cos(angle) * 0.4, -60, 43.6 + Math.sin(angle) * 0.4);
					}
				}
			});
		});
		context.takeScreenshot("blocks");
		return result;
	}

	private static void animate(TestSingleplayerContext world, int tick, boolean turn) {
		world.getServer().runCommand("particle flame 101.5 -58.5 4 0.5 0.4 0.3 0.02 4 force");
		world.getServer().runOnServer(server -> {
			int i = 0;
			for (Entity entity : world.getConnection().getServerLevel().getAllEntities()) {
				if (entity.entityTags().contains("moving")) {
					double angle = tick * 0.7 + i;
					entity.setPos(97 + i * 1.4 + Math.cos(angle) * 0.9, entity.getY(), 5 + i % 3 + Math.sin(angle) * 0.9);
					float yaw = turn ? (float) Math.toDegrees(angle) : 180;
					entity.setYRot(yaw);
					entity.setYHeadRot(yaw + (turn ? 20 : 0));
					entity.setYBodyRot(yaw);
					i++;
				}
			}
		});
	}

	private Result measure(ClientGameTestContext context, String name, ObjIntConsumer<LocalPlayer> step) {
		return measure(context, name, step, tick -> { });
	}

	private Result measure(ClientGameTestContext context, String name, ObjIntConsumer<LocalPlayer> step, IntConsumer server) {
		return measure(context, name, step, server, TICKS);
	}

	private Result measure(ClientGameTestContext context, String name, ObjIntConsumer<LocalPlayer> step, IntConsumer server, int ticks) {
		context.waitTicks(3);
		probe.drain();
		probe.drainColors();
		handProbe.drain();
		handProbe.drainColors();
		behindProbe.drain();
		behindProbe.drainColors();
		translucencyProbe.drain();
		reactiveProbe.drain();
		for (int i = 0; i < ticks; i++) {
			int tick = i;
			server.accept(tick);
			context.runOnClient(mc -> step.accept(mc.player, tick));
			context.waitTick();
		}
		context.waitTicks(3);
		double explained = evaluateReactive(name);
		// Edges that a moving camera blurs are the rest.
		// Packs move their rain around, so there it is only searched for in the picture. Slow snow hides from that,
		// and a moving camera adds edges that differ on a dry day too.
		require(CONTROL || !(SHADER ? name.equals("rain") : name.startsWith("rain") || name.startsWith("snow")) || explained >= (SHADER || foreignRain ? 0.5 : 0.95),
			"the reactive mask misses too much of the rain or snow");
		return evaluate(probe, name, ticks);
	}

	private static boolean upscaled() {
		return Vectorius.upscaler().settings().method != UpscaleSettings.Method.OFF;
	}

	/** Share of the screen without rain, with the camera still and moving. */
	private final double[] changedWhenDry = new double[2];

	private boolean foreignRain;

	private double evaluateReactive(String name) {
		List<ReactiveProbe.Sample> samples = reactiveProbe.drain();
		lastReactive = samples;
		if (samples.isEmpty()) {
			return 1;
		}
		double checked = total(samples, ReactiveProbe.Sample::checked);
		double wrong = total(samples, ReactiveProbe.Sample::wrong);
		LOG.info(String.format(Locale.ROOT, "RESULT %s reactive: wrong color on %.3f%% of the screen, of which marked %.1f%% (%.1f%% of the error), marked in all %.2f%%"
				+ "; picture alone: %.1f%% of the wrong, %.2f%% in all; weather on %.2f%%, %.1f%% of the wrong, picture sees %.1f%% of those",
			name, wrong / checked * 100, total(samples, ReactiveProbe.Sample::wrongMarked) / wrong * 100,
			samples.stream().mapToDouble(ReactiveProbe.Sample::errorMarked).sum() / samples.stream().mapToDouble(ReactiveProbe.Sample::error).sum() * 100,
			total(samples, ReactiveProbe.Sample::marked) / checked * 100,
			total(samples, ReactiveProbe.Sample::wrongPicture) / wrong * 100, total(samples, ReactiveProbe.Sample::picture) / checked * 100,
			total(samples, ReactiveProbe.Sample::weather) / checked * 100, total(samples, ReactiveProbe.Sample::wrongWeather) / wrong * 100,
			total(samples, ReactiveProbe.Sample::wrongWeatherPicture) / total(samples, ReactiveProbe.Sample::wrongWeather) * 100));
		saveMap(name + "-reactive", samples.stream().max(Comparator.comparingInt(ReactiveProbe.Sample::wrong)).orElseThrow().map());
		double marked = total(samples, ReactiveProbe.Sample::wrongMarked);
		if (upscaled()) {
			// Moving the frame by less than a pixel changes colors on a dry day as well, and that is not the rain.
			boolean moving = name.endsWith("-move");
			if (name.startsWith("dry")) {
				changedWhenDry[moving ? 1 : 0] = wrong / checked;
			} else {
				double dry = Math.min(changedWhenDry[moving ? 1 : 0] * checked, wrong - marked);
				LOG.info(String.format(Locale.ROOT, "RESULT %s reactive: not marked %.2f%% of the screen, and %.2f%% changes when dry", name, (wrong - marked) / checked * 100, changedWhenDry[moving ? 1 : 0] * 100));
				wrong -= dry;
			}
		}
		// Some packs draw rain so faint that hardly any pixel changes visibly.
		foreignRain = REPLACED && total(samples, ReactiveProbe.Sample::weather) == 0;
		return (SHADER || foreignRain) && wrong / checked < 0.01 ? 1 : marked / wrong;
	}

	/** Pixels of objects where no vector was right, and the color shows it: does the mask have them? */
	private void evaluateRejected(String name, List<Sample> samples) {
		int marked = 0;
		int missed = 0;
		for (int back = 1; back <= Math.min(samples.size(), lastReactive.size()); back++) {
			byte[] vectors = samples.get(samples.size() - back).map();
			byte[] mask = lastReactive.get(lastReactive.size() - back).map();
			for (int i = 0; i < vectors.length; i++) {
				if (vectors[i] == 7) {
					marked += mask[i] == 6 ? 1 : 0;
					missed += mask[i] == 3 ? 1 : 0;
				}
			}
		}
		if (marked + missed > 100) {
			LOG.info(String.format(Locale.ROOT, "RESULT %s rejected: %d px with a wrong vector and another color, %.1f%% of them marked", name, marked + missed, marked * 100.0 / (marked + missed)));
		}
	}

	private static double total(List<ReactiveProbe.Sample> samples, ToIntFunction<ReactiveProbe.Sample> value) {
		return samples.stream().mapToInt(value).asLongStream().sum();
	}

	private Result evaluate(ReprojectionProbe probe, String name, int ticks) {
		List<Sample> all = probe.drain();
		if (probe == this.probe) {
			evaluateRejected(name, all);
		}
		List<Sample> samples = all.stream().filter(sample -> sample.scenery() + sample.object() > 1000).toList();
		List<ColorSample> colors = probe.drainColors();
		require(CONTROL || samples.size() >= ticks / 2, name + ": only " + samples.size() + " usable frames");
		// Frames where the camera stood still would flatter the average.
		List<Sample> moving = samples.stream().filter(sample -> sample.medianSpeed() > 0.05).toList();
		List<Sample> used = moving.isEmpty() ? samples : moving;
		double scenery = sum(used, Sample::scenery);
		double right = sum(used, Sample::right);
		double hidden = sum(used, Sample::hidden);
		double hand = sum(used, Sample::hand);
		double newborn = sum(used, Sample::newborn);
		double object = sum(used, Sample::object);
		double visible = object - sum(used, Sample::objectHidden);
		Result result = new Result(right / (scenery - hidden), sum(used, Sample::rightWithout) / scenery,
			sum(used, Sample::rightPushed) / (scenery - sum(used, Sample::hiddenPushed)), hidden / scenery,
			hand == 0 ? 1 : sum(used, Sample::handRight) / hand,
			used.stream().mapToDouble(Sample::medianSpeed).average().orElse(0),
			object == 0 ? 1 : sum(used, Sample::objectRight) / visible,
			object == 0 ? 0 : sum(used, Sample::geometryOnly) / visible,
			colors.stream().mapToDouble(ColorSample::object).sum() / Math.max(1e-9, colors.stream().mapToDouble(ColorSample::objectPushed).sum()),
			newborn / (scenery + object + hand + newborn), object / (scenery + object + hand + newborn), measureFirstPerson(name));
		double sceneryColor = colors.stream().mapToDouble(ColorSample::scenery).sum() / Math.max(1e-9, colors.stream().mapToDouble(ColorSample::sceneryPushed).sum());
		LOG.info(String.format(Locale.ROOT, "RESULT %s: right %.3f%% (raw %.2f%%, hidden before %.2f%%), pushed 2px %.1f%%, "
				+ "without %.1f%%, hand %s, speed %.2f px, %d frames",
			name, result.with * 100, right / scenery * 100, hidden / scenery * 100,
			result.pushed * 100, result.without * 100,
			hand == 0 ? "-" : String.format(Locale.ROOT, "%.1f%%", result.hand * 100), result.speed, used.size()));
		if (object > 0) {
			LOG.info(String.format(Locale.ROOT, "RESULT %s objects: right %.3f%% (geometry only %.3f%%, hidden before %.2f%%), color error %.2f of 2 px off (scenery %.2f, %d fast px), new %.2f%%, %.2f%% of the screen",
				name, result.objects * 100, result.geometryOnly * 100,
				sum(used, Sample::objectHidden) / object * 100, result.objectColor, sceneryColor, colors.stream().mapToInt(ColorSample::moving).sum(), result.newborn * 100, result.objectShare * 100));
		}
		saveMap(name + "-wrong", used.stream().max(Comparator.comparingInt(sample -> count(sample.map(), 7))).orElseThrow().map());
		saveMap(name + "-most", used.stream().max(Comparator.comparingInt(Sample::object)).orElseThrow().map());
		saveMap(name, used.stream().max(Comparator.comparingInt(sample -> sample.scenery() - sample.right() - sample.hidden()
			+ sample.object() - sample.objectRight() - sample.objectHidden())).orElseThrow().map());
		return result;
	}

	private Hand measureFirstPerson(String name) {
		List<Sample> samples = handProbe.drain().stream().filter(sample -> sample.object() + sample.newborn() > 0).toList();
		List<ColorSample> colors = handProbe.drainColors();
		if (samples.isEmpty()) {
			return new Hand(1, 0, 0, 0, 0, 0);
		}
		double object = sum(samples, Sample::object);
		double visible = object - sum(samples, Sample::objectHidden);
		double newborn = sum(samples, Sample::newborn);
		double rest = sum(samples, Sample::scenery) + sum(samples, Sample::hand);
		Hand hand = new Hand(sum(samples, Sample::objectRight) / visible, sum(samples, Sample::geometryOnly) / visible, newborn / (object + newborn),
			SHADER ? 0 : rest / (rest + object + newborn),
			colors.stream().mapToDouble(ColorSample::object).sum() / Math.max(1e-9, colors.stream().mapToDouble(ColorSample::objectPushed).sum()), (long) object);
		LOG.info(String.format(Locale.ROOT, "RESULT %s first person: right %.3f%% (geometry only %.3f%%, hidden before %.2f%%), new %.2f%%, not followed %.3f%%, color error %.2f of 2 px off, %d px, %d frames",
			name, hand.right * 100, hand.geometryOnly * 100, sum(samples, Sample::objectHidden) / object * 100, hand.newborn * 100, hand.uncovered * 100, hand.color, hand.pixels, samples.size()));
		saveMap(name + "-firstperson", samples.stream().max(Comparator.comparingInt(sample -> sample.object() - sample.objectRight() - sample.objectHidden())).orElseThrow().map());
		return hand;
	}

	private static double sum(List<Sample> samples, ToIntFunction<Sample> value) {
		return samples.stream().mapToInt(value).asLongStream().sum();
	}

	/** Grey right, blue hidden before, orange too fine, red wrong, green hand right, yellow hand wrong. */
	private static int count(byte[] map, int value) {
		int count = 0;
		for (byte pixel : map) {
			count += pixel == value ? 1 : 0;
		}
		return count;
	}

	static void saveMap(String name, byte[] map) {
		int[] colors = {0x000000, 0x707070, 0x3060FF, 0xFF0000, 0x30C030, 0xFFFF00, 0xD0D0D0, 0xFF00FF, 0xFF9000};
		BufferedImage image = new BufferedImage(ReprojectionProbe.WIDTH, ReprojectionProbe.HEIGHT, BufferedImage.TYPE_INT_RGB);
		for (int i = 0; i < map.length; i++) {
			image.setRGB(i % ReprojectionProbe.WIDTH, ReprojectionProbe.HEIGHT - 1 - i / ReprojectionProbe.WIDTH, colors[map[i]]);
		}
		try {
			ImageIO.write(image, "png", new File("map-" + name + ".png"));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
