/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.vectorius.Vectorius;
import dev.vectorius.compat.Loader;
import dev.vectorius.compat.sodium.Dropdown;
import dev.vectorius.gui.LibrariesScreen;
import dev.vectorius.gui.UpscaleScreen;
import dev.vectorius.frames.FrameMethod;
import dev.vectorius.latency.LatencyMode;
import dev.vectorius.upscale.UpscaleSettings;
import dev.vectorius.upscale.UpscaleSettings.Method;
import dev.vectorius.upscale.UpscaleSettings.Quality;
import net.caffeinemc.mods.sodium.client.config.ConfigManager;
import net.caffeinemc.mods.sodium.client.config.structure.ExternalButtonOption;
import net.caffeinemc.mods.sodium.client.config.structure.ModOptions;
import net.caffeinemc.mods.sodium.client.config.structure.Option;
import net.caffeinemc.mods.sodium.client.config.structure.OptionPage;
import net.caffeinemc.mods.sodium.client.config.structure.StatefulOption;
import net.caffeinemc.mods.sodium.client.gui.VideoSettingsScreen;
import net.caffeinemc.mods.sodium.client.gui.options.control.AbstractOptionList;
import net.caffeinemc.mods.sodium.client.gui.options.control.ControlElement;
import net.caffeinemc.mods.sodium.client.gui.prompt.ScreenPrompt;
import net.caffeinemc.mods.sodium.client.gui.prompt.ScreenPromptable;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import org.slf4j.LoggerFactory;

import java.util.stream.Stream;

/** The page in the video settings of Sodium says and changes the same as the screen of F8. */
public final class MenuTest implements FabricClientGameTest {
	private static final boolean SHADER = Boolean.getBoolean("vectorius.test.shader");
	/** The option of the last list, which is not among the widgets while it is open. */
	private static double[] where;

	@Override
	public void runTest(ClientGameTestContext context) {
		boolean iris = Loader.isLoaded("iris");
		var loaded = context.computeOnClient(mc -> {
			mc.getLanguageManager().setSelected("es_es");
			return mc.reloadResourcePacks();
		});
		context.waitFor(mc -> loaded.isDone() && mc.gui.overlay() == null, 20 * 60);
		context.getInput().resizeWindow(1600, 900);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			context.runOnClient(mc -> {
				UpscaleSettings settings = settings();
				settings.method = Method.BUILT_IN;
				settings.quality = Quality.BALANCED;
				settings.sharpness = 0.37F;
				settings.shaderVignette = false;
				Vectorius.upscaler().settingsChanged();
				// An empty world is faster than the screen, and then no pictures are made.
				Vectorius.frames().setAlways(true);
			});
			context.waitTicks(SHADER ? 80 : 20);

			open(context);
			context.runOnClient(mc -> {
				require(value("upscaler") == Method.BUILT_IN && value("quality") == Quality.BALANCED && value("scale").equals(59) && value("sharpness").equals(37), "it does not show what is set");
				require(!ConfigManager.CONFIG.anyOptionChanged(), "opening it changes something");
				require((option("shader_vignette") != null) == iris, "the vignette of shaders is only for Iris");
			});
			context.takeScreenshot("menu-open");

			// A list to choose from, with the mouse and with the keyboard.
			click(context, place(context, "upscaler", 0));
			context.runOnClient(mc -> require(prompt() instanceof Dropdown && value("upscaler") == Method.BUILT_IN, "a click does not open the list"));
			context.getInput().setCursorPos(3, 3);
			context.waitTicks(5);
			context.takeScreenshot("menu-list");
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(2);
			context.runOnClient(mc -> require(prompt() == null && mc.gui.screen() instanceof VideoSettingsScreen && value("upscaler") == Method.BUILT_IN, "escape does not only close the list"));
			click(context, place(context, "quality", 0));
			// Native, Quality, Balanced: the second row, without a custom scale at the end.
			click(context, place(context, "quality", 2));
			context.runOnClient(mc -> require(prompt() == null && value("quality") == Quality.QUALITY && value("scale").equals(67), "the second of the list gives " + value("quality")));
			click(context, place(context, "quality", 0));
			context.getInput().pressKey(InputConstants.KEY_DOWN);
			context.getInput().pressKey(InputConstants.KEY_RETURN);
			context.waitTicks(2);
			context.runOnClient(mc -> require(prompt() == null && value("quality") != Quality.QUALITY, "the keyboard does not choose"));
			click(context, place(context, "latency", 0));
			context.takeScreenshot("menu-list-latency");
			click(context, new double[] {5, 5});
			context.runOnClient(mc -> require(prompt() == null, "a click outside does not close the list"));
			context.getInput().resizeWindow(1100, 650);
			context.waitTicks(5);
			click(context, place(context, "latency", 0));
			context.getInput().setCursorPos(3, 3);
			context.waitTicks(2);
			context.takeScreenshot("menu-list-small");
			context.getInput().resizeWindow(1600, 900);
			context.waitTicks(5);
			context.runOnClient(mc -> {
				require(prompt() == null, "another size leaves the list open");
				ConfigManager.CONFIG.resetAllOptionsFromBindings();
			});

			// Each moves the other.
			together(context, "scale", 72, 72, Quality.CUSTOM);
			context.waitTicks(5);
			context.takeScreenshot("menu-custom");
			apply(context);
			context.runOnClient(mc -> require(settings().scale() == 72 && UpscaleSettings.load().scale() == 72 && Vectorius.upscaler().renderWidth() == Math.round(1600 * 0.72F),
				"the scale is not applied: " + settings().scale() + ", " + Vectorius.upscaler().renderWidth()));
			together(context, "quality", Quality.QUALITY, 67, Quality.QUALITY);
			together(context, "quality", Quality.CUSTOM, 72, Quality.CUSTOM);
			together(context, "scale", 100, 100, Quality.NATIVE);
			context.runOnClient(mc -> {
				ConfigManager.CONFIG.resetAllOptionsFromBindings();
				require(value("scale").equals(72) && value("quality") == Quality.CUSTOM && settings().scale() == 72, "undoing loses the custom scale");
			});
			together(context, "quality", Quality.NATIVE, 100, Quality.NATIVE);
			apply(context);
			// Nothing custom is saved any more: it goes on to the next one.
			together(context, "quality", Quality.CUSTOM, 33, Quality.ULTRA_PERFORMANCE);
			together(context, "quality", Quality.CUSTOM, 100, Quality.NATIVE);
			together(context, "quality", Quality.BALANCED, 59, Quality.BALANCED);
			apply(context);

			change(context, "quality", Quality.PERFORMANCE);
			change(context, "sharpness", 60);
			change(context, "latency", LatencyMode.LATENCYFLEX);
			boolean frames = context.computeOnClient(mc -> Vectorius.frames().isAvailable());
			context.runOnClient(mc -> require(option("frames").isEnabled() == frames, "frame generation where it does not work"));
			if (frames) {
				change(context, "frames", FrameMethod.FSR);
			}
			if (iris) {
				change(context, "shader_vignette", true);
			}
			context.runOnClient(mc -> require(settings().quality == Quality.BALANCED, "changed before applying"));
			context.waitTicks(5);
			context.takeScreenshot("menu-changed");
			apply(context);
			context.runOnClient(mc -> {
				UpscaleSettings saved = UpscaleSettings.load();
				for (UpscaleSettings now : new UpscaleSettings[] {settings(), saved}) {
					require(now.quality == Quality.PERFORMANCE && now.sharpness == 0.6F && now.latency == LatencyMode.LATENCYFLEX && now.frames == (frames ? FrameMethod.FSR : FrameMethod.OFF) && now.shaderVignette == iris, "applying does not change or save it");
				}
				require(mc.gui.screen() instanceof VideoSettingsScreen, "applying closes it");
			});

			change(context, "upscaler", Method.OFF);
			context.runOnClient(mc -> require(!option("quality").isEnabled() && !option("sharpness").isEnabled(), "without upscaler there is no quality"));
			context.waitTicks(5);
			context.takeScreenshot("menu-off");
			apply(context);
			context.runOnClient(mc -> mc.gui.setScreen(null));
			context.waitTicks(10);
			context.runOnClient(mc -> require(!Vectorius.upscaler().isDrawing(), "still upscaling"));
			context.runOnClient(mc -> require(Vectorius.latency().running() == LatencyMode.LATENCYFLEX, "another way of reducing latency works"));
			context.runOnClient(mc -> require(Vectorius.frames().isRunning() == frames && (!frames || Vectorius.frames().methodName().startsWith("FSR 4")), "no pictures between frames"));

			// The files, and back.
			open(context);
			change(context, "upscaler", Method.AUTO);
			apply(context);
			context.runOnClient(mc -> ((ExternalButtonOption) option("libraries")).getCurrentScreenConsumer().accept(mc.gui.screen()));
			context.waitForScreen(LibrariesScreen.class);
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitForScreen(VideoSettingsScreen.class);
			context.runOnClient(mc -> mc.gui.setScreen(null));
			context.waitTicks(SHADER ? 80 : 20);
			context.runOnClient(mc -> require(Vectorius.upscaler().isDrawing(), "not upscaling"));

			// The same with F8.
			context.runOnClient(mc -> {
				settings().setScale(80);
				mc.gui.setScreen(new UpscaleScreen(null, mc.options));
			});
			context.waitTicks(5);
			context.takeScreenshot("menu-f8-custom");
			context.getInput().pressKey(InputConstants.KEY_TAB);
			context.getInput().pressKey(InputConstants.KEY_TAB);
			context.getInput().pressKey(InputConstants.KEY_RETURN);
			context.waitTicks(5);
			context.takeScreenshot("menu-f8-native");
			context.getInput().pressKey(InputConstants.KEY_TAB);
			// One percent each.
			for (int i = 0; i < 5; i++) {
				context.getInput().pressKey(InputConstants.KEY_LEFT);
			}
			context.waitTicks(20);
			context.takeScreenshot("menu-f8-slider");
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(SHADER ? 80 : 20);
			context.runOnClient(mc -> require(settings().quality == Quality.CUSTOM && settings().scale() == 95, "the slider of F8 gives " + settings().scale()));

			// And with the mouse, a bit to the right of the middle.
			context.runOnClient(mc -> mc.gui.setScreen(new UpscaleScreen(null, mc.options)));
			context.waitTicks(5);
			context.getInput().setCursorPos(1000, 290);
			context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
			context.waitTicks(5);
			context.takeScreenshot("menu-f8-mouse");
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(SHADER ? 80 : 20);
			context.runOnClient(mc -> require(settings().quality == Quality.CUSTOM && settings().scale() > 75 && settings().scale() < 87, "the mouse gives " + settings().scale()));

			// What F8 changes is seen here.
			context.getInput().pressKey(InputConstants.KEY_F8);
			context.waitForScreen(UpscaleScreen.class);
			context.getInput().pressKey(InputConstants.KEY_TAB);
			context.getInput().pressKey(InputConstants.KEY_RETURN);
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(SHADER ? 80 : 20);
			open(context);
			context.runOnClient(mc -> require(settings().method != Method.AUTO && value("upscaler") == settings().method, "it does not see what F8 changed"));
			context.runOnClient(mc -> mc.gui.setScreen(null));
			LoggerFactory.getLogger("VectoriusTest").info("RESULT menu: the page of Sodium works{}", iris ? ", with Iris" : "");
		}
	}

	private static void open(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			ModOptions ours = ConfigManager.CONFIG.getModOptions().stream().filter(mod -> mod.configId().equals("vectorius")).findFirst().orElseThrow();
			mc.gui.setScreen(VideoSettingsScreen.createScreen(null, (OptionPage) ours.pages().getFirst()));
		});
		context.waitForScreen(VideoSettingsScreen.class);
		context.waitTicks(10);
	}

	private static ScreenPrompt prompt() {
		return ((ScreenPromptable) Minecraft.getInstance().gui.screen()).getPrompt();
	}

	/** Where an option is on the screen, or that row of the list below it. */
	private static double[] place(ClientGameTestContext context, String name, int row) {
		return context.computeOnClient(mc -> {
			ControlElement element = mc.gui.screen().children().isEmpty() ? null : lists(mc.gui.screen()).flatMap(list -> list.getControls().stream()).filter(control -> control.getOption() == option(name)).findFirst().orElse(null);
			if (element != null) {
				where = new double[] {element.getLimitX() - 20, element.getCenterY(), element.getLimitY()};
			}
			double scale = mc.getWindow().getGuiScale();
			return new double[] {where[0] * scale, (row == 0 ? where[1] : where[2] + 16 * row - 8) * scale};
		});
	}

	private static Stream<AbstractOptionList> lists(Screen screen) {
		return screen.children().stream().filter(AbstractOptionList.class::isInstance).map(AbstractOptionList.class::cast);
	}

	private static void click(ClientGameTestContext context, double[] place) {
		context.getInput().setCursorPos(place[0], place[1]);
		context.waitTicks(2);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(3);
	}

	private static void change(ClientGameTestContext context, String name, Object value) {
		context.runOnClient(mc -> stateful(name).modifyValue(value));
	}

	private static void together(ClientGameTestContext context, String name, Object picked, int scale, Quality quality) {
		change(context, name, picked);
		context.runOnClient(mc -> require(value("scale").equals(scale) && value("quality") == quality,
			picked + " gives " + value("scale") + " and " + value("quality")));
	}

	/** What its button does. */
	private static void apply(ClientGameTestContext context) {
		context.runOnClient(mc -> ConfigManager.CONFIG.applyAllOptions());
		context.waitTicks(SHADER ? 80 : 20);
	}

	private static Option option(String name) {
		return ConfigManager.CONFIG.getOption(Identifier.fromNamespaceAndPath("vectorius", name));
	}

	@SuppressWarnings("unchecked")
	private static StatefulOption<Object> stateful(String name) {
		return (StatefulOption<Object>) option(name);
	}

	private static Object value(String name) {
		return stateful(name).getValidatedValue();
	}

	private static UpscaleSettings settings() {
		return Vectorius.upscaler().settings();
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
